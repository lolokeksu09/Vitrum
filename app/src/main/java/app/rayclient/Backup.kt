package app.rayclient

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
import java.io.ByteArrayOutputStream
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** Файл не от Vitrum, повреждён или версии, которую это приложение не знает. Текст показывается пользователю. */
class BackupFormatException(message: String) : Exception(message)

/**
 * Зашифрованная резервная копия настроек и серверов. Файл: JSON-конверт {magic, v, kdf, it, salt, iv, ct}; ключ из пароля через PBKDF2-HMAC-SHA256,
 * шифрование AES-256-GCM (подмена файла ломает расшифровку), AAD привязывает данные к формату. Внутри: все значения хранилища «ray» (настройки и
 * списки), включая JSON-конфигурации авто-серверов. Чувствительные поля защищаются паролем, ключ Keystore не экспортируется.
 * Не входят: история стабильности, кэш баз и журнал. Версия 1 читается для совместимости.
 */
object Backup {
    private const val MAGIC = "vitrum-backup"
    private const val VERSION = 2
    private fun aad(version: Int) = "vitrum-backup-v$version".toByteArray(Charsets.UTF_8)
    const val ITER = 210_000
    const val MIN_PASSWORD = 8
    private val SEALED = AppStatePersistence.protectedKeys
    private val enc = Base64.getEncoder(); private val dec = Base64.getDecoder()

    private fun key(pw: String, salt: ByteArray, iter: Int): SecretKeySpec {
        val spec = PBEKeySpec(pw.toCharArray(), salt, iter, 256)
        try { return SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded, "AES") } finally { spec.clearPassword() }
    }

    /** Значения хранилища в JSON с типами: s строка, b флаг, i число, l длинное, f дробное. Прочие типы пропускаются. */
    internal fun toPayload(values: Map<String, Any?>, version: Int = VERSION): String {
        val o = JSONObject()
        for ((k, v) in values) {
            val e = when (v) {
                is String -> JSONObject().put("t", "s").put("v", v)
                is Boolean -> JSONObject().put("t", "b").put("v", v)
                is Int -> JSONObject().put("t", "i").put("v", v)
                is Long -> JSONObject().put("t", "l").put("v", v)
                is Float -> JSONObject().put("t", "f").put("v", v.toDouble())
                else -> null
            }
            if (e != null) o.put(k, e)
        }
        return JSONObject().put("app", "vitrum").put("fmt", version).put("prefs", o).toString()
    }

    internal fun fromPayload(json: String, version: Int = VERSION): Map<String, Any> {
        val root = runCatching { JSONObject(json) }.getOrNull()
        if (root == null || root.optString("app") != "vitrum" || root.optInt("fmt") != version) throw BackupFormatException("Это не резервная копия Vitrum или версия формата неизвестна")
        val p = root.optJSONObject("prefs") ?: throw BackupFormatException("В копии нет данных")
        val out = LinkedHashMap<String, Any>()
        for (k in p.keys()) {
            val e = p.getJSONObject(k); val v = e.get("v")
            out[k] = when (e.getString("t")) {
                "s" -> v as? String ?: throw BackupFormatException("Копия повреждена")
                "b" -> v as? Boolean ?: throw BackupFormatException("Копия повреждена")
                "i" -> exactInt(v) ?: throw BackupFormatException("Копия повреждена")
                "l" -> exactLong(v) ?: throw BackupFormatException("Копия повреждена")
                "f" -> (v as? Number)?.toFloat()?.takeIf { it.isFinite() } ?: throw BackupFormatException("Копия повреждена")
                else -> throw BackupFormatException("Копия повреждена")
            }
        }
        return out
    }

    private fun exactInt(value: Any): Int? = (value as? Number)?.let {
        runCatching { java.math.BigDecimal(it.toString()).intValueExact() }.getOrNull()
    }

    private fun exactLong(value: Any): Long? = (value as? Number)?.let {
        runCatching { java.math.BigDecimal(it.toString()).longValueExact() }.getOrNull()
    }

    /** Файл копии из значений. Медленно (PBKDF2): вызывать не на главном потоке. */
    fun seal(values: Map<String, Any?>, password: String, iter: Int = ITER): String = sealVersion(values, password, iter, VERSION)

    internal fun sealVersion(values: Map<String, Any?>, password: String, iter: Int, version: Int): String {
        require(version in 1..VERSION && iter in 100_000..2_000_000)
        val rnd = SecureRandom(); val salt = ByteArray(16).also { rnd.nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE, key(password, salt, iter)); c.updateAAD(aad(version))
        val ct = c.doFinal(toPayload(values, version).toByteArray(Charsets.UTF_8))
        return JSONObject().put("magic", MAGIC).put("v", version).put("kdf", "pbkdf2-sha256").put("it", iter)
            .put("salt", enc.encodeToString(salt)).put("iv", enc.encodeToString(c.iv)).put("ct", enc.encodeToString(ct)).toString()
    }

    /** Значения из файла. null — неверный пароль или файл изменён. BackupFormatException — это не копия Vitrum. */
    fun open(file: String, password: String): Map<String, Any>? {
        val o = runCatching { JSONObject(file) }.getOrNull()
        if (o == null || o.optString("magic") != MAGIC) throw BackupFormatException("Это не резервная копия Vitrum")
        val version = o.optInt("v")
        if (version !in 1..VERSION || o.optString("kdf") != "pbkdf2-sha256") throw BackupFormatException("Версия копии не поддерживается этим приложением")
        val iter = o.optInt("it"); if (iter !in 100_000..2_000_000) throw BackupFormatException("Копия повреждена")
        val plain = runCatching {
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, key(password, dec.decode(o.getString("salt")), iter), GCMParameterSpec(128, dec.decode(o.getString("iv")))); c.updateAAD(aad(version))
            String(c.doFinal(dec.decode(o.getString("ct"))), Charsets.UTF_8)
        }.getOrNull() ?: return null
        return try { fromPayload(plain, version) } catch (e: BackupFormatException) { throw e } catch (_: Exception) { throw BackupFormatException("Копия повреждена") }
    }

    const val MAX_FILE_BYTES = 8_000_000

    /** Reads at most limit+1 bytes from an untrusted document. */
    internal fun readLimited(input: InputStream, limit: Int = MAX_FILE_BYTES): String? {
        require(limit >= 0)
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var size = 0
        while (true) {
            val wanted = minOf(buffer.size.toLong(), limit.toLong() - size + 1).toInt()
            val n = input.read(buffer, 0, wanted)
            if (n < 0) break
            if (n == 0) {
                // Some document providers violate the bulk-read contract. Ensure progress.
                val single = input.read()
                if (single < 0) break
                if (size == limit) return null
                out.write(single)
                size++
                continue
            }
            if (n > limit - size) return null
            size += n
            out.write(buffer, 0, n)
        }
        return out.toString("UTF-8")
    }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("ray", Context.MODE_PRIVATE)

    /** Legacy settings excluded from import and export; the obsolete privilege toggle cannot be restored. */
    private val NEVER_RESTORED = setOf("rootOn")

    fun restorable(key: String): Boolean = key !in NEVER_RESTORED

    /** Snapshot of persisted preferences and matching auto-server plans. */
    fun collect(ctx: Context): Map<String, Any?>? {
        return synchronized(AppState) {
        if (AppState.frozen) return null
        val out = AppStatePersistence.portableSnapshot(prefs(ctx).all, Vault.opener()) {
            AutoStore.export(ctx)
        } ?: return null
        runCatching { normalizeRestore(out) }.getOrNull()
    }

    }

    /** Legacy v1 copies did not carry auto plans and copied the old Keystore policy ciphertext.
     * Keep ordinary servers; remove dangling auto references and invalidate unportable policy.
     * For new copies, reject inconsistent references before any storage mutation.
     */
    internal fun normalizeRestore(values: Map<String, Any>, openLegacyPolicy: (String) -> String? = { null }): Map<String, Any> {
        val out = LinkedHashMap(values)
        AppStatePersistence.validateRestoreCollections(out)
        for (k in SEALED) require(out[k] == null || out[k] is String)
        val legacy = AutoStore.PREF_KEY !in out
        val servers = JSONArray(out["servers"] as? String ?: "[]")
        val subs = JSONArray(out["subs"] as? String ?: "[]")
        // A restored catalog must also be readable by the next AppState.init.
        // Validate the same required subscription fields before any preference edit.
        val subIds = AppStatePersistence.subscriptions(subs.toString()).map { it.id }.toSet()
        require(subIds.size == subs.length() && subIds.none { it.isBlank() })
        val auto = out[AutoStore.PREF_KEY] as? String ?: "{}"
        val (plans, owners) = AutoStore.decode(auto)
        val retained = JSONArray()
        val ids = HashSet<String>()
        val links = HashSet<String>()
        val autoKeys = HashSet<String>()
        for (i in 0 until servers.length()) {
            val server = servers.getJSONObject(i)
            val id = server.getString("id")
            val link = server.getString("link")
            val owner = server.optString("subId")
            require(id.isNotBlank() && server.getString("name").isNotEmpty() && link.isNotBlank())
            if (AutoSub.isAuto(link) && legacy) continue
            require(owner.isEmpty() || owner in subIds)
            if (AutoSub.isAuto(link)) {
                require(owner.isNotBlank() && owners[link] == owner && link in plans)
                autoKeys += link
            }
            require(ids.add(id))
            links += link
            retained.put(server)
        }
        out["servers"] = retained.toString()
        out["subs"] = subs.toString()
        out[AutoStore.PREF_KEY] = AutoStore.encode(plans.filterKeys { it in autoKeys }, owners.filterKeys { it in autoKeys })
        if ((out["selected"] as? String) !in ids) out.remove("selected")
        val favs = JSONArray(out["favs"] as? String ?: "[]")
        out["favs"] = JSONArray((0 until favs.length()).map { favs.getString(it) }.filter { !AutoSub.isAuto(it) || it in links }).toString()
        JSONArray(out["ssids"] as? String ?: "[]").let { arr -> for (i in 0 until arr.length()) arr.getString(i) }
        val rawPolicy = out["networkServerPolicy"] as? String
        val plainPolicy = if (legacy && rawPolicy?.startsWith("v1:") == true) openLegacyPolicy(rawPolicy) else rawPolicy
        if (plainPolicy == null) out.remove("networkServerPolicy")
        else out["networkServerPolicy"] = NetworkServerPolicy.fromJson(JSONObject(plainPolicy)).removeMissingServers { it in ids }.toJson().toString()
        return out.filterKeys(::restorable)
    }

    /** Freeze saves before replacing the one preference snapshot. Caller must restart after success. */
    fun restore(ctx: Context, values: Map<String, Any>): Boolean {
        return synchronized(AppState) {
        if (AppState.frozen || RayVpnService.connected || RayVpnService.busy || RayVpnService.blocked || RayVpnService.switching) return false
        val normalized = runCatching { normalizeRestore(values, Vault::open) }.getOrNull() ?: return false
        val prepared = BackupRestoreTransaction.prepare(normalized, SEALED) {
            Vault.sealFields(it, emptySet())
        } ?: return false
        val p = prefs(ctx)
        val previous = p.all
        fun write(snapshot: Map<String, *>): Boolean {
            val e = p.edit().clear()
            for ((k, v) in snapshot) when (v) {
                is String -> e.putString(k, v)
                is Boolean -> e.putBoolean(k, v)
                is Int -> e.putInt(k, v)
                is Long -> e.putLong(k, v)
                is Float -> e.putFloat(k, v)
                is Set<*> -> e.putStringSet(k, v.filterIsInstance<String>().toSet())
            }
            return e.commit()
        }
        SubscriptionReviewOwner.invalidate()
        BackupRestoreTransaction.replace(previous, prepared, { AppState.frozen = it }, ::write) ==
            BackupRestoreTransaction.Result.RESTORED
    }

    }

    /** Сколько серверов и подписок в копии (для окна подтверждения). */
    fun counts(values: Map<String, Any>): Pair<Int, Int> =
        (values["servers"] as? String)?.let { runCatching { JSONArray(it).length() }.getOrNull() }.let { it ?: 0 } to
            (values["subs"] as? String)?.let { runCatching { JSONArray(it).length() }.getOrNull() }.let { it ?: 0 }
}

package app.rayclient

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Шифрование AES-GCM. Формат: "v1:<iv>:<шифртекст>" (base64). Любая подмена данных ломает расшифровку. */
object Crypt {
    private val enc = Base64.getEncoder(); private val dec = Base64.getDecoder()

    fun encrypt(key: SecretKey, plain: String): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE, key)
        return "v1:" + enc.encodeToString(c.iv) + ":" + enc.encodeToString(c.doFinal(plain.toByteArray(Charsets.UTF_8)))
    }

    /** null — строка не в нашем формате, ключ не подходит или данные изменены. */
    fun decrypt(key: SecretKey, s: String): String? = runCatching {
        val p = s.split(':'); if (p.size != 3 || p[0] != "v1") return null
        val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, dec.decode(p[1])))
        String(c.doFinal(dec.decode(p[2])), Charsets.UTF_8)
    }.getOrNull()
}

/** Ключ хранится в Android Keystore и не покидает его: ссылки серверов и подписок лежат на диске только в зашифрованном виде. */
object Vault {
    private const val ALIAS = "vitrum_data"

    @Synchronized private fun key(createIfMissing: Boolean = true): SecretKey? = runCatching {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = ks.getKey(ALIAS, null)
        if (existing != null || !createIfMissing || ks.containsAlias(ALIAS))
            return existing as? SecretKey
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
        }.generateKey()
    }.getOrNull()

    /** null — Keystore недоступен: открытым текстом не храним, вызывающий оставляет прежние данные на диске. */
    fun seal(plain: String): String? = key()?.let { runCatching { Crypt.encrypt(it, plain) }.getOrNull() }

    /** Prepare a complete snapshot using one Keystore lookup, without retaining a key or plaintext cache. */
    internal fun sealFields(fields: Map<String, String>, locked: Set<String>): Map<String, String>? {
        if (locked.isNotEmpty()) return null
        val secret = key() ?: return null
        return AppStatePersistence.sealSnapshot(fields, locked) { plain ->
            runCatching { Crypt.encrypt(secret, plain) }.getOrNull()
        }
    }

    /**
     * Ordinary saves authenticate every existing encrypted field with one fresh key lookup.
     * Unchanged values retain their authenticated ciphertext; changed and legacy values get a new IV.
     * Restore still uses sealFields, since a validated restore explicitly replaces stored data.
     */
    internal fun prepareSave(fields: Map<String, String>, stored: Map<String, *>, locked: Set<String>): Map<String, String>? {
        if (locked.isNotEmpty() || fields.keys.any { stored.containsKey(it) && stored[it] !is String }) return null
        val hasCiphertext = fields.keys.any { (stored[it] as? String)?.startsWith("v1:") == true }
        val secret = key(createIfMissing = !hasCiphertext) ?: return null
        return AppStatePersistence.prepareProtectedSave(fields, stored, locked,
            { Crypt.decrypt(secret, it) }, { runCatching { Crypt.encrypt(secret, it) }.getOrNull() })
    }

    /** Operation-scoped opener: no global key or plaintext cache, no key creation during reads. */
    internal fun opener(): (String) -> String? {
        val secret by lazy { key(createIfMissing = false) }
        return { stored -> openWith(stored) { encrypted -> secret?.let { Crypt.decrypt(it, encrypted) } } }
    }

    /** Расшифровывает; старые данные без шифрования читает как есть (перешифруются при ближайшем сохранении).
     *  null — расшифровать не удалось: данные на диске трогать нельзя, иначе пустой список затрёт их. */
    fun open(stored: String): String? = openWith(stored) { s -> key(createIfMissing = false)?.let { Crypt.decrypt(it, s) } }

    internal fun openWith(stored: String, decrypt: (String) -> String?): String? = if (!stored.startsWith("v1:")) stored else decrypt(stored)
}

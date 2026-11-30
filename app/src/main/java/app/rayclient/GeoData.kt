package app.rayclient

import android.content.Context
import android.system.Os
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Свежая база IP для России (geoip.dat проекта runetfreedom, ≈18 МБ). Она добавляет метку geoip:ru-whitelist («белые» IP мобильных сетей)
 * и точнее определяет российские адреса. Скачивается по желанию, проверяется по контрольной сумме из релиза и пробным запуском Xray.
 * Базу доменов (geosite) берём встроенную: версия runetfreedom весит 73 МБ, а нужных меток в ней не больше.
 */
object GeoData {
    const val BASE = "https://github.com/runetfreedom/russia-v2ray-rules-dat/releases/latest/download/"
    internal enum class Stage { DOWNLOAD, CONTENT, XRAY, PUBLISH, DONE }
    internal data class Attempt(val stage: Stage, val at: Long, val reason: String? = null, val digest: String? = null)
    internal var attempt by mutableStateOf<Attempt?>(null)
        private set
    private fun report(stage: Stage, reason: String? = null, digest: String? = null) {
        attempt = Attempt(stage, System.currentTimeMillis(), reason, digest)
    }
    private const val MIN = 1_000_000L
    private const val MAX = 120_000_000L

    fun dir(ctx: Context) = File(ctx.filesDir, "geo-ru")
    fun ready(ctx: Context) = File(dir(ctx), "geoip.dat").let { it.exists() && it.length() > MIN } && File(dir(ctx), "geosite.dat").exists()

    /** Каталог баз для Xray: скачанный, если включён и исправен, иначе встроенный. */
    fun assetDir(ctx: Context): String = if (AppState.ruGeo && ready(ctx)) dir(ctx).absolutePath else ctx.filesDir.absolutePath

    fun parseSha(text: String): String? = Regex("""\b[0-9a-fA-F]{64}\b""").find(text)?.value?.lowercase()

    fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { ins -> val buf = ByteArray(65536); while (true) { val n = ins.read(buf); if (n < 0) break; md.update(buf, 0, n) } }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun open(url: String): HttpURLConnection {
        require(url.startsWith("https://")) { "нужен https" }
        return (URL(url).openConnection() as HttpURLConnection).apply { connectTimeout = 20000; readTimeout = 60000 }
    }

    /** Записывает поток во временный файл и публикует его только после проверки размера и SHA-256. */
    internal fun writeVerified(input: java.io.InputStream, expected: String, dest: File): String? = try {
        val tmp = File(dest.path + ".part")
        var total = 0L
        input.use { ins -> FileOutputStream(tmp).use { out ->
            val buf = ByteArray(65536)
            while (true) { val n = ins.read(buf); if (n < 0) break; total += n; if (total > MAX) error("файл слишком большой"); out.write(buf, 0, n) }
            out.fd.sync()
        } }
        when {
            total < MIN -> { tmp.delete(); "файл слишком маленький" }
            sha256(tmp) != expected -> { tmp.delete(); "контрольная сумма не совпала" }
            else -> { SafeFileReplace.publish(tmp, dest); null }
        }
    } catch (e: Exception) {
        File(dest.path + ".part").delete()
        "${e.javaClass.simpleName}: ${e.message ?: ""}".trim()
    }

    /** Скачивает url в dest через временный файл и сверяет SHA-256 с файлом shaUrl. Возвращает текст ошибки или null. */
    fun fetchVerified(url: String, shaUrl: String, dest: File): String? = try {
        val checksum = open(shaUrl)
        val expected = try {
            checksum.inputStream.use { parseSha(BoundedNetworkInput.readUtf8(it, 4096)) }
        } finally { checksum.disconnect() }
        if (expected == null) "нет контрольной суммы"
        else {
            val download = open(url)
            try { writeVerified(download.inputStream, expected, dest) }
            finally { download.disconnect() }
        }
    } catch (e: Exception) { "${e.javaClass.simpleName}: ${e.message ?: ""}".trim() }

    /** Пробный запуск Xray с этой базой: если файл битый или без нужных меток, процесс сразу завершится. */
    private fun validate(ctx: Context, assets: File): Boolean {
        val cfg = File(ctx.filesDir, "geo-test.json").apply { writeText("""{"routing":{"rules":[{"type":"field","ip":["geoip:ru-whitelist","geoip:ru"],"outboundTag":"direct"},{"type":"field","domain":["geosite:category-ru"],"outboundTag":"direct"}]},"outbounds":[{"tag":"direct","protocol":"freedom"}]}""") }
        val log = File(ctx.filesDir, "geo-test.log").apply { writeText("") }
        var pid = 0
        return try {
            pid = Native.start(xrayPath(ctx), cfg.absolutePath, assets.absolutePath, log.absolutePath, -1)
            var alive = pid > 0; repeat(12) { if (alive) { Thread.sleep(250); alive = Native.isRunning(pid) } }
            if (!alive) pid = 0   // завершившийся процесс уже убран alive(): его PID трогать нельзя
            alive
        } finally { stopNativeProcessIfStarted(pid) { Native.stop(it) }; runCatching { cfg.delete(); log.delete() } }
    }

    /** Скачать, проверить и включить базу. Работает в фоне, итог в AppState.message. */
    @Synchronized fun update(ctx: Context, enableAfter: Boolean = false) {
        if (AppState.ruGeoBusy || AppState.frozen) return
        AppState.ruGeoBusy = true
        report(Stage.DOWNLOAD)
        val app = ctx.applicationContext
        Thread {
            var staging: File? = null
            try {
                val d = dir(app).apply { mkdirs() }
                val work = java.nio.file.Files.createTempDirectory(d.toPath(), ".stage-").toFile()
                staging = work
                val candidate = File(work, "geoip.dat")
                val err = fetchVerified(BASE + "geoip.dat", BASE + "geoip.dat.sha256sum", candidate)
                if (err != null) {
                    report(Stage.DOWNLOAD, "Не удалось скачать базу")
                    AppState.message = "Не удалось скачать базу"; return@Thread
                }
                val digest = sha256(candidate)
                report(Stage.CONTENT, digest = digest)
                val bad = GeoSanity.check(candidate)
                if (bad != null) {
                    report(Stage.CONTENT, bad, digest)
                    AppState.message = "База отклонена: $bad"; return@Thread
                }
                val bundled = File(app.filesDir, "geosite.dat")
                val gs = File(work, "geosite.dat")
                runCatching { Os.symlink(bundled.absolutePath, gs.absolutePath) }.onFailure { bundled.copyTo(gs, overwrite = true) }
                report(Stage.XRAY, digest = digest)
                if (!validate(app, work)) {
                    report(Stage.XRAY, "Xray не принял скачанную базу, оставлена прежняя", digest)
                    AppState.message = "Xray не принял скачанную базу, оставлена прежняя"
                    return@Thread
                }
                report(Stage.PUBLISH, digest = digest)
                synchronized(AppState) {
                    if (AppState.frozen) {
                        report(Stage.PUBLISH, "Обновление не применено", digest)
                        return@Thread
                    }
                    val liveSite = File(d, "geosite.dat")
                    if (!liveSite.exists()) {
                        runCatching { Os.symlink(bundled.absolutePath, liveSite.absolutePath) }
                            .onFailure {
                                val siteCandidate = File.createTempFile(".site-", ".part", d)
                                try {
                                    FileOutputStream(siteCandidate).use { out -> bundled.inputStream().use { it.copyTo(out) }; out.fd.sync() }
                                    SafeFileReplace.publish(siteCandidate, liveSite)
                                } finally { siteCandidate.delete() }
                            }
                    }
                    val pending = File.createTempFile(".geo-", ".part", d)
                    try {
                        // Move the verified candidate into the live directory without copying its bytes.
                        java.nio.file.Files.move(candidate.toPath(), pending.toPath(),
                            java.nio.file.StandardCopyOption.ATOMIC_MOVE, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
                        SafeFileReplace.publish(pending, File(d, "geoip.dat"))
                    } finally { pending.delete() }
                    AppState.ruGeoAt = System.currentTimeMillis()
                    if (enableAfter) AppState.ruGeo = true
                    AppState.save()
                }
                report(Stage.DONE, digest = digest)
                AppState.message = if (RayVpnService.connected) "Базы для России обновлены. Они применятся при следующем подключении" else "Базы для России обновлены"
            } catch (_: Exception) {
                val previous = attempt
                report(previous?.stage ?: Stage.DOWNLOAD, "Не удалось обновить базу", previous?.digest)
                AppState.message = "Не удалось обновить базу"
            }
            finally { staging?.deleteRecursively(); AppState.ruGeoBusy = false }
        }.start()
    }

    @Synchronized fun delete(ctx: Context) { if (AppState.ruGeoBusy || AppState.frozen) return; runCatching { dir(ctx).deleteRecursively() }; AppState.ruGeoAt = 0L }
}

package app.rayclient

import android.content.Context
import java.io.File

/**
 * One isolated Xray lifetime for each ordinary batch or auto plan.
 * The live VPN process and its TUN descriptor are never passed here.
 * Each result is bound to the captured server and (for JSON) exact plan.
 */
internal class ServerProbeEngine(
    private val context: Context,
    private val strategy: Int,
    private val isCurrent: (Server) -> Boolean
) {
    internal class Target(val server: Server, val plan: AutoPlan?)
    internal class Endpoint(val target: Target, val connector: Connector, val protocol: String)
    private data class Ordinary(val target: Target, val parsed: ParsedLink, val ip: String)

    private fun capture(server: Server) = Target(server,
        if (server.isAuto) AutoStore.get(context, server.link) else null)

    fun current(target: Target): Boolean = isCurrent(target.server) &&
        (!target.server.isAuto || AutoStore.get(context, target.server.link) === target.plan)

    private fun awaitSocket(handle: Int, socket: File): Boolean {
        if (handle <= 0) return false
        repeat(40) {
            if (!Native.isRunning(handle)) return false
            if (socket.exists()) return true
            Thread.sleep(150)
        }
        return false
    }

    /** Each invocation owns its directory, config, log, sockets and opaque process handle. */
    private fun withProcess(config: (File) -> String, action: (File, Int) -> Unit): Boolean {
        var dir: File? = null
        var handle = 0
        return try {
            val work = java.nio.file.Files.createTempDirectory(context.filesDir.toPath(), "pb-").toFile()
            dir = work
            val cfg = File(work, "config.json").apply { writeText(config(work)) }
            val log = File(work, "xray.log").apply { writeText("") }
            handle = Native.start(xrayPath(context), cfg.absolutePath, context.filesDir.absolutePath, log.absolutePath, -1)
            if (handle <= 0) false else { action(work, handle); true }
        } catch (_: Exception) {
            false
        } finally {
            runCatching { stopNativeProcessIfStarted(handle) { Native.stop(it) } }
            runCatching { dir?.deleteRecursively() }
        }
    }

    fun run(
        servers: List<Server>,
        workers: Int,
        onFailure: (Target, String) -> Unit,
        measure: (Endpoint) -> Unit
    ) {
        val targets = servers.filter(isCurrent).map(::capture)
        fun fail(target: Target, note: String) {
            if (current(target)) onFailure(target, note)
        }
        fun sample(target: Target, socket: File, handle: Int, protocol: String) {
            if (!current(target)) return
            try {
                if (!awaitSocket(handle, socket)) {
                    fail(target, "проверка не запустилась")
                    return
                }
                if (current(target)) measure(Endpoint(target, Pinger.connector(socket.absolutePath), protocol))
            } catch (_: Exception) {
                fail(target, "проверка не запустилась")
            }
        }
        // Keep ordinary probes batched in one process. Speed runs with one worker;
        // latency/game keep shared IPs sequential and bound auto-plan processes to two.
        ProbeDispatch.run(targets, { it.server.isAuto }, workers,
            ordinary = { batch, parallelism ->
                val parsed = batch.mapNotNull { target ->
                    if (!current(target)) return@mapNotNull null
                    runCatching {
                        val parsed = Links.parse(target.server.link)
                        target to parsed
                    }.getOrElse { fail(target, "адрес не найден"); null }
                }
                val addresses = ProbeDns.shared.resolve(parsed.map { it.second.host }.toSet(), 8000) { batch.any(::current) }
                val items = parsed.mapNotNull { (target, link) ->
                    if (!current(target)) null else addresses[link.host]?.let { Ordinary(target, link, it) }
                        ?: run { fail(target, "адрес не найден"); null }
                }
                if (items.isNotEmpty() && batch.any(::current)) {
                    val started = withProcess({ dir ->
                        ConfigBuilder.buildProbe(items.map { it.parsed to it.ip }, dir.absolutePath)
                    }) { dir, handle ->
                        // The serial case retains order, even when IPs repeat.
                        val indices = items.indices.toList()
                        val groups = if (parallelism == 1) listOf(indices) else indices.groupBy { items[it].ip }.values.toList()
                        ProbeWorkers.forEach(groups, parallelism) { group ->
                            group.forEach { index ->
                                val item = items[index]
                                sample(item.target, File(dir, "p$index.sock"), handle, item.parsed.proto)
                            }
                        }
                    }
                    if (!started) items.forEach { fail(it.target, "проверка не запустилась") }
                }
            },
            auto = auto@{ target ->
                if (!current(target)) return@auto
                val plan = target.plan
                if (plan == null) { fail(target, "конфигурация авто-сервера не найдена"); return@auto }
                try {
                    val ips = ProbeDns.shared.resolve(AutoSub.domains(plan), 8000) { current(target) }
                    val pinned = AutoSub.pinAddresses(plan) { ips[it] }
                    if (pinned == null) { fail(target, "адрес не найден"); return@auto }
                    if (!current(target)) return@auto
                    val started = withProcess({ dir ->
                        ConfigBuilder.buildAutoProbe(pinned, File(dir, "p.sock").absolutePath, strategy)
                    }) { dir, handle -> sample(target, File(dir, "p.sock"), handle, "auto") }
                    if (!started) fail(target, "проверка не запустилась")
                } catch (_: Exception) {
                    fail(target, "проверка не запустилась")
                }
            })
    }
}

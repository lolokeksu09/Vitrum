package app.rayclient

import java.util.concurrent.CancellationException

/** Parsed names only; never retain outbound JSON or publish credentials to logs. */
internal class SubscriptionCandidate(val link: String, val name: String)

internal object SubscriptionImport {
    fun parse(text: String, allowed: () -> Boolean,
              nameOf: (String) -> String = { Links.parse(it).name }): List<SubscriptionCandidate> {
        val seen = HashSet<String>()
        val result = ArrayList<SubscriptionCandidate>()
        for (raw in text.lineSequence()) {
            if (!allowed()) throw CancellationException()
            val link = raw.trim()
            if (!Links.isSupported(link) || !seen.add(link)) continue
            val name = try { nameOf(link) } catch (e: CancellationException) { throw e }
                catch (_: Exception) { continue }
            result += SubscriptionCandidate(link, name)
        }
        if (!allowed()) throw CancellationException()
        return result
    }

    /** Resolve identities against the live catalog at the commit boundary, not during parsing. */
    fun materialize(candidates: List<SubscriptionCandidate>, current: List<Server>,
                    subId: String, newId: () -> String): List<Server> {
        val known = current.asSequence().filter { it.subId == subId && !it.isAuto }
            .associate { it.link to it.id }
        return candidates.map { Server(known[it.link] ?: newId(), it.name, it.link, subId) }
    }
}

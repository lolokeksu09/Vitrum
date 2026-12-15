package app.rayclient

import java.util.concurrent.CancellationException

/** Parsed names only; never retain outbound JSON or publish credentials to logs. */
internal class SubscriptionCandidate(val link: String, val name: String)

internal data class SubscriptionImportCounts(val accepted: Int, val rejected: Int, val duplicates: Int = 0)
internal data class SubscriptionImportResult(val candidates: List<SubscriptionCandidate>, val counts: SubscriptionImportCounts)

/** Reject an ambiguous destructive refresh, but allow additions and clean intentional removals.
 * No individual stale credential is silently merged into a new response.
 */
internal object SubscriptionReplacementPolicy {
    fun preserve(previous: Set<String>, incoming: Set<String>, rejected: Int): Boolean =
        previous.isNotEmpty() && (incoming.isEmpty() ||
            (rejected > 0 && previous.any { it !in incoming }))
}

internal object SubscriptionImport {
    fun parse(text: String, allowed: () -> Boolean,
              nameOf: (String) -> String = { Links.parse(it).name }): List<SubscriptionCandidate> =
        parseDetailed(text, allowed, nameOf).candidates

    fun parseDetailed(text: String, allowed: () -> Boolean,
                      nameOf: (String) -> String = { Links.parse(it).name }): SubscriptionImportResult {
        val seen = HashSet<String>()
        val result = ArrayList<SubscriptionCandidate>()
        var rejected = 0
        var duplicates = 0
        for (raw in text.lineSequence()) {
            if (!allowed()) throw CancellationException()
            val link = raw.trim().trimStart('\uFEFF')
            if (link.isBlank() || link.startsWith("#")) continue
            if (!Links.isSupported(link)) {
                // Count recognizable unsupported URI records, not panel prose or web links.
                val scheme = link.substringBefore("://", "")
                if (scheme.isNotEmpty() && scheme.all { it.isLetterOrDigit() || it in "+-." } &&
                    !scheme.equals("http", true) && !scheme.equals("https", true)) rejected++
                continue
            }
            if (!seen.add(link)) { duplicates++; continue }
            val name = try { nameOf(link) } catch (e: CancellationException) { throw e }
                catch (_: Exception) { rejected++; continue }
            result += SubscriptionCandidate(link, name)
        }
        if (!allowed()) throw CancellationException()
        return SubscriptionImportResult(result, SubscriptionImportCounts(result.size, rejected, duplicates))
    }

    /** Resolve identities against the live catalog at the commit boundary, not during parsing. */
    fun materialize(candidates: List<SubscriptionCandidate>, current: List<Server>,
                    subId: String, newId: () -> String): List<Server> {
        val known = current.asSequence().filter { it.subId == subId && !it.isAuto }
            .associate { it.link to it.id }
        return candidates.map { Server(known[it.link] ?: newId(), it.name, it.link, subId) }
    }
}

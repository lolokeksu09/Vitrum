package app.rayclient

/** Presentation filtering only. Hidden entries are never removed from the draft. */
internal object RoutingAppListPolicy {
    fun visible(apps: List<Pair<String, String>>, query: String, selected: Set<String>? = null): List<Pair<String, String>> {
        val q = query.trim()
        return apps.filter { (name, pkg) ->
            (selected == null || pkg in selected) &&
                (q.isEmpty() || name.contains(q, true) || pkg.contains(q, true))
        }
    }

    fun duplicateNames(apps: List<Pair<String, String>>): Set<String> =
        apps.groupingBy { it.first.lowercase() }.eachCount().filterValues { it > 1 }.keys

    fun showPackage(name: String, pkg: String, duplicateNames: Set<String>, query: String, explicit: Boolean): Boolean =
        explicit || name.lowercase() in duplicateNames ||
            (query.isNotBlank() && pkg.contains(query.trim(), true) && !name.contains(query.trim(), true))
}

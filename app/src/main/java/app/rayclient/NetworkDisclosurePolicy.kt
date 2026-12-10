package app.rayclient

/** Disclosure is independent of persisted network settings and their effects. */
internal object NetworkDisclosurePolicy {
    val sections = setOf("dns", "fragment", "fingerprint", "tunnel", "ping")

    fun toggle(current: List<String>, id: String): ArrayList<String> {
        val result = current.filter { it in sections }.distinct().toMutableList()
        if (id in sections) {
            if (id in result) result.remove(id) else result.add(id)
        }
        return ArrayList(result)
    }
}

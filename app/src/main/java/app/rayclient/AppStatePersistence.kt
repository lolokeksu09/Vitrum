package app.rayclient

import org.json.JSONArray
import org.json.JSONObject

/** Existing ray preferences schema, without Compose state or Android context. */
internal object AppStatePersistence {
    fun <T> readField(key: String, locked: MutableSet<String>, read: () -> String?,
                      open: (String) -> String?, decode: (String) -> T): T? {
        return try {
            val raw = read() ?: throw IllegalStateException()
            val plain = open(raw) ?: throw IllegalStateException()
            decode(plain)
        } catch (_: Exception) {
            locked += key
            null
        }
    }

    private fun <T> decodeArray(raw: String, decode: (JSONObject) -> T): List<T> = decodeArray(JSONArray(raw), decode)

    private fun <T> decodeArray(array: JSONArray, decode: (JSONObject) -> T): List<T> =
        List(array.length()) { decode(array.getJSONObject(it)) }

    fun servers(raw: String): List<Server> = decodeArray(raw) {
        Server(it.getString("id"), it.getString("name"), it.getString("link"), it.optString("subId").ifEmpty { null })
    }
    fun subscriptions(raw: String): List<Sub> = decodeArray(raw) {
        Sub(it.getString("id"), it.getString("url"), it.getString("name"), it.optLong("updated"),
            it.optLong("used"), it.optLong("total"), it.optLong("expire"), it.optString("support"), it.optString("announce"), it.optString("routing"),
            it.optInt("ih"), it.optLong("rf"), it.optString("pg"), it.optString("fb"), it.optString("dn"), it.optBoolean("js"))
    }
    fun strings(raw: String): List<String> = strings(JSONArray(raw))
    private fun strings(array: JSONArray): List<String> = List(array.length()) { array.getString(it) }
    fun rules(raw: String): List<Rule> = decodeArray(raw, ::rule)
    private fun rule(it: JSONObject) = Rule(it.getInt("k"), it.getString("v"), it.getInt("a"), it.optBoolean("e", true))
    fun profiles(raw: String): List<Profile> = decodeArray(raw) { o ->
        Profile(o.getString("id"), o.getString("name"), decodeArray(o.getJSONArray("rules"), ::rule),
            strings(o.getJSONArray("presets")).toSet(), o.optBoolean("exRu"), o.optBoolean("wl"),
            o.optInt("ds", 1), o.optInt("df", 0).coerceIn(0, 2))
    }

    fun encodeServers(values: List<Server>): String = JSONArray().also { a ->
        values.forEach { a.put(JSONObject().put("id", it.id).put("name", it.name).put("link", it.link).put("subId", it.subId ?: "")) }
    }.toString()
    fun encodeSubscriptions(values: List<Sub>): String = JSONArray().also { a ->
        values.forEach { a.put(JSONObject().put("id", it.id).put("url", it.url).put("name", it.name).put("updated", it.updated)
            .put("used", it.used).put("total", it.total).put("expire", it.expire).put("support", it.support).put("announce", it.announce).put("routing", it.routing)
            .put("ih", it.intervalH).put("rf", it.refill).put("pg", it.page).put("fb", it.fallback).put("dn", it.declinedUrl).put("js", it.json)) }
    }.toString()
    fun encodeRules(values: List<Rule>): JSONArray = JSONArray().also { a ->
        values.forEach { a.put(JSONObject().put("k", it.kind).put("v", it.value).put("a", it.action).put("e", it.enabled)) }
    }
    fun encodeProfiles(values: List<Profile>): String = JSONArray().also { a ->
        values.forEach { p -> a.put(JSONObject().put("id", p.id).put("name", p.name).put("exRu", p.exceptRu).put("wl", p.wl).put("ds", p.ds).put("df", p.dflt)
            .put("rules", encodeRules(p.rules)).put("presets", JSONArray(p.presets.toList()))) }
    }.toString()

    /**
     * Reuse existing authenticated ciphertext only when it represents the exact requested value.
     * Never repair an unreadable encrypted value by overwriting it, and never reuse legacy plaintext.
     * This prepares a complete snapshot before any preference edit.
     */
    fun prepareProtectedSave(fields: Map<String, String>, stored: Map<String, *>, locked: Set<String>,
                             decrypt: (String) -> String?, seal: (String) -> String?): Map<String, String>? {
        if (locked.isNotEmpty()) return null
        val result = LinkedHashMap<String, String>()
        for ((key, value) in fields) {
            val old = stored[key]
            if (stored.containsKey(key) && old !is String) return null
            if (old is String && old.startsWith("v1:")) {
                val plain = decrypt(old) ?: return null
                if (plain == value) {
                    result[key] = old
                    continue
                }
            }
            result[key] = seal(value) ?: return null
        }
        return result
    }

    /** All fields must be readable before replacing the shared preference snapshot. */
    fun sealSnapshot(fields: Map<String, String>, locked: Set<String>, seal: (String) -> String?): Map<String, String>? {
        if (locked.isNotEmpty()) return null
        val result = LinkedHashMap<String, String>()
        for ((key, value) in fields) result[key] = seal(value) ?: return null
        return result
    }
}

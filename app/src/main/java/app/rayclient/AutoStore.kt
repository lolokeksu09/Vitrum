package app.rayclient

import android.content.Context
import android.util.AtomicFile
import org.json.JSONObject
import java.io.File

/** Commit a new in-memory snapshot only after encrypted persistence succeeds. */
internal class AutoStoreState {
    private class State(val plans: Map<String, AutoPlan>, val owners: Map<String, String>)
    private var current = State(emptyMap(), emptyMap())
    val plans: Map<String, AutoPlan> get() = current.plans
    val subOf: Map<String, String> get() = current.owners

    fun initialize(plans: Map<String, AutoPlan>, owners: Map<String, String>) {
        current = State(HashMap(plans), HashMap(owners))
    }

    fun replace(
        subId: String,
        refs: List<AutoRef>,
        persist: (Map<String, AutoPlan>, Map<String, String>) -> Boolean
    ): Boolean {
        val nextPlans = HashMap(plans)
        val nextOwners = HashMap(subOf)
        val iterator = nextOwners.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (entry.value == subId) {
                nextPlans.remove(entry.key)
                iterator.remove()
            }
        }
        refs.forEach { nextPlans[it.key] = it.plan; nextOwners[it.key] = subId }
        val next = State(nextPlans, nextOwners)
        if (!persist(next.plans, next.owners)) return false
        current = next
        return true
    }
}

/** Конфигурации авто-серверов с секретами хранятся зашифрованными через Vault. */
object AutoStore {
    private val state = AutoStoreState()
    private var loaded = false
    private var unreadable = false

    internal const val PREF_KEY = "autoPlans"
    private fun prefs(c: Context) = c.getSharedPreferences("ray", Context.MODE_PRIVATE)
    private fun file(c: Context) = File(c.filesDir, "autosub.dat")

    internal fun encode(plans: Map<String, AutoPlan>, owners: Map<String, String>): String {
        val root = JSONObject()
        plans.forEach { (k, p) -> root.put(k, JSONObject().put("sub", owners.getValue(k)).put("plan", AutoSub.toJson(p))) }
        return root.toString()
    }

    internal fun decode(plain: String): Pair<Map<String, AutoPlan>, Map<String, String>> {
        val root = JSONObject(plain)
        val plans = HashMap<String, AutoPlan>()
        val owners = HashMap<String, String>()
        for (k in root.keys()) {
            val o = root.getJSONObject(k)
            val owner = o.getString("sub")
            require(AutoSub.isAuto(k) && owner.isNotBlank() && k.startsWith(AutoSub.SCHEME + owner + "/"))
            val plan = AutoSub.fromJson(o.getJSONObject("plan"))
            require(plan.outbounds.isNotEmpty() && plan.balancers.isNotEmpty())
            plans[k] = plan
            owners[k] = owner
        }
        return plans to owners
    }

    @Synchronized internal fun export(c: Context): String? {
        load(c)
        return if (unreadable) null else encode(state.plans, state.subOf)
    }

    @Synchronized fun load(c: Context) {
        if (loaded) return
        loaded = true
        val f = file(c)
        try {
            // New storage is authoritative even when empty. Never revive the legacy file
            // after a restore/deletion; the old encrypted file remains as a migration fallback.
            val raw = if (prefs(c).contains(PREF_KEY)) {
                prefs(c).getString(PREF_KEY, null) ?: error("Keystore недоступен")
            } else {
                if (!f.exists() && !File(f.path + ".bak").exists()) return
                AtomicFile(f).openRead().bufferedReader(Charsets.UTF_8).use { it.readText() }
            }
            val plain = Vault.open(raw) ?: error("Keystore недоступен")
            val (plans, owners) = decode(plain)
            state.initialize(plans, owners)
        } catch (_: Exception) {
            // A corrupt or undecryptable file must never be overwritten.
            unreadable = true
        }
    }

    @Synchronized fun get(c: Context, link: String): AutoPlan? {
        load(c)
        return state.plans[link]
    }

    /**
     * Caller holds AppState before acquiring this monitor. Only a confirmed shared
     * catalog/plan commit publishes the replacement plan map.
     */
    @Synchronized internal fun replaceCatalog(
        c: Context, subId: String, refs: List<AutoRef>,
        persist: (String) -> Boolean
    ): Boolean {
        load(c)
        if (unreadable) return false
        return state.replace(subId, refs) { plans, owners ->
            persist(encode(plans, owners))
        }
    }
}

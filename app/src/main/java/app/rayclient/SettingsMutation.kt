package app.rayclient

import kotlin.reflect.KMutableProperty0

/** Reversible in-memory settings edits, executed under the existing AppState monitor. */
internal class SettingsEdit {
    private val undo = ArrayList<() -> Unit>()
    val changed: Boolean get() = undo.isNotEmpty()

    fun <T> set(read: () -> T, write: (T) -> Unit, next: T) {
        val old = read()
        if (old == next) return
        undo += { write(old) }
        write(next)
    }

    fun <T> set(property: KMutableProperty0<T>, next: T) = set(property::get, property::set, next)

    internal fun rollback() {
        for (i in undo.indices.reversed()) undo[i]()
        undo.clear()
    }
}

internal object SettingsMutation {
    /** Demo edits remain in memory; normal edits roll back if snapshot submission is rejected. */
    fun apply(frozen: Boolean, preview: Boolean = false, change: SettingsEdit.() -> Unit,
              persist: () -> Boolean): Boolean {
        if (frozen) return false
        val edit = SettingsEdit()
        var accepted = false
        try {
            edit.change()
            if (!edit.changed) return false
            accepted = preview || persist()
            return accepted
        } finally {
            if (!accepted) edit.rollback()
        }
    }
}

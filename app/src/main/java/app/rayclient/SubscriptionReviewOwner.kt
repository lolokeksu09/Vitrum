package app.rayclient

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Private proposals are process-local. Only their bounded projection leaves the owner. */
internal object SubscriptionReviewOwner {
    private val slot = SubscriptionReviewSlot()
    private val published = MutableStateFlow<SubscriptionReviewUi?>(null)
    val state = published.asStateFlow()

    private fun now() = SystemClock.elapsedRealtime()
    private fun publish() { published.value = slot.ui }

    fun begin(sub: Sub): Long? = synchronized(AppState) {
        val ticket = slot.begin(sub, now())
        publish()
        if (ticket != null) Handler(Looper.getMainLooper()).postDelayed({
            synchronized(AppState) { slot.expire(now()); publish() }
        }, SubscriptionReviewSlot.TTL_MS)
        ticket
    }
    fun active(ticket: Long) = synchronized(AppState) { slot.active(ticket, now()).also { publish() } }
    fun stage(ticket: Long, value: SubscriptionReviewProposal) = synchronized(AppState) {
        slot.stage(ticket, value, now()).also { publish() }
    }
    fun take(ticket: Long) = synchronized(AppState) { slot.take(ticket, now()).also { publish() } }
    fun finishDownload(ticket: Long) = synchronized(AppState) { slot.finishDownload(ticket, now()); publish() }
    fun cancel(ticket: Long) = synchronized(AppState) { slot.cancel(ticket); publish() }
    fun invalidate() = synchronized(AppState) { slot.invalidate(); publish() }
}

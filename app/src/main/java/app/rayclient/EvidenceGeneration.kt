package app.rayclient

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.updateAndGet

/** Single concurrent owner of the synchronous token and its observable invalidation. */
internal class EvidenceGeneration {
    private val generation = MutableStateFlow(0L)
    val token: Long get() = generation.value

    fun advance(): Long = generation.updateAndGet { it + 1 }

    /** Re-read external snapshot state even when invalidation leaves its observable fields unchanged. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun <T> observe(snapshots: () -> Flow<T>): Flow<T> =
        generation.flatMapLatest { snapshots() }.distinctUntilChanged()
}

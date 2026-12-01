package app.rayclient

/** A user-requested proof owns its own result, not the lifetime of the VPN session. */
internal data class ManualProofRequest(val generation: Long, val requestId: Long)

internal class ManualProofOwnership(private val generation: EvidenceGeneration) {
    private var sequence = 0L

    @Synchronized fun begin(expectedGeneration: Long): ManualProofRequest? {
        if (generation.token != expectedGeneration) return null
        return ManualProofRequest(expectedGeneration, ++sequence)
    }

    @Synchronized fun isCurrent(request: ManualProofRequest): Boolean =
        request.generation == generation.token && request.requestId == sequence
}

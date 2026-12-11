package app.rayclient

/** Existing on-disk health schema, written incrementally instead of building a JSON object tree.
 * Keys are exactly the validated history hashes; do not expose source server links. */
internal object HealthJsonWriter {
    private val hashKey = Regex("[0-9a-f]{16}")

    fun write(buckets: Map<String, Collection<Sample>>, out: Appendable) {
        out.append('{')
        var firstBucket = true
        for ((key, samples) in buckets) {
            require(hashKey.matches(key)) { "invalid health history key" }
            if (!firstBucket) out.append(',')
            firstBucket = false
            out.append('"').append(key).append('"').append(':').append('[')
            var firstSample = true
            for (sample in samples) {
                if (!firstSample) out.append(',')
                firstSample = false
                out.append('[').append(sample.t.toString()).append(',')
                    .append(if (sample.ok) '1' else '0').append(',')
                    .append(sample.ms.toString())
                if (sample.method != HealthMethod.UNKNOWN)
                    out.append(',').append(sample.method.code.toString())
                out.append(']')
            }
            out.append(']')
        }
        out.append('}')
    }
}

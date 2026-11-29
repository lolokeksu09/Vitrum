package app.rayclient

internal object DiagnosticPresentation {
    fun hasJitter(samples: List<Int>): Boolean = samples.count { it >= 0 } >= 2
    fun validGameTarget(text: String): Boolean {
        if (text.isBlank() || text.any { it.isISOControl() }) return false
        val target = GameStats.parseTarget(text) ?: return false
        return target.host.isNotBlank() && target.port in 1..65535 &&
            target.host.none { it.isWhitespace() } && target.path.none { it.isWhitespace() || it.isISOControl() }
    }
}

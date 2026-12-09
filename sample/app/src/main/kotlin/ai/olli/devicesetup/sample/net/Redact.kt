package ai.olli.devicesetup.sample.net

/**
 * Hides secrets in the Log box (it can be shared): keeps the first / last 4 characters and the
 * length, enough to compare two values ("eyJh…X9kQ (412 chars)").
 */
object Redact {
    fun secret(value: String?): String = when {
        value == null -> "null"
        value.isEmpty() -> "\"\""
        value.length <= 8 -> "•••• (${value.length} chars)"
        else -> "${value.take(4)}…${value.takeLast(4)} (${value.length} chars)"
    }

    /** JSON keys whose value is a secret: tokens, passwords, keys. */
    private val SECRET_JSON = Regex(
        "(\"[A-Za-z0-9_]*(?:token|pass|password|pwd|secret|key)[A-Za-z0-9_]*\"\\s*:\\s*)\"((?:[^\"\\\\]|\\\\.)*)\"",
        RegexOption.IGNORE_CASE,
    )

    /** The same JSON text with the secret values replaced by [secret]. */
    fun json(text: String): String = SECRET_JSON.replace(text) { m ->
        m.groupValues[1] + "\"" + secret(m.groupValues[2]) + "\""
    }
}

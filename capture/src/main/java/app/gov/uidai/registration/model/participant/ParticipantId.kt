package app.gov.uidai.registration.model.participant

/** Operator-entered participant ID: 1-64 characters of [A-Za-z0-9_-]. */
object ParticipantId {
    const val MAX_LENGTH = 64
    private val PATTERN = Regex("^[A-Za-z0-9_-]{1,$MAX_LENGTH}$")

    fun isValid(value: String): Boolean = PATTERN.matches(value)

    /** Trims surrounding whitespace only; the result still has to pass [isValid]. */
    fun normalize(raw: String): String = raw.trim()
}

package app.gov.uidai.registration.model.participant

import app.gov.uidai.registration.data.remote.network.ApiResult

/** Typed failures of the participant API. Messages never carry the reference ID. */
sealed class ParticipantError(message: String) : Exception(message) {
    /** POST 409: the participant ID is taken. */
    class AlreadyExists : ParticipantError("This participant ID already exists")
    /** GET 404. */
    class NotFound : ParticipantError("Participant not found")
    /** 400, or rejected locally before any call (bad participant ID / empty reference ID). */
    class Invalid : ParticipantError("Invalid participant ID")
    /** No response: offline, DNS, timeout, TLS. */
    class Network : ParticipantError("Network error. Please check your connection and try again.")
    /** Any other HTTP status (401/403 after token refresh, 5xx, unexpected 2xx body...). */
    class Unexpected(val httpCode: Int?) : ParticipantError("Something went wrong (code ${httpCode ?: "-"})")
}

fun ParticipantError.toApiError(): ApiResult.Error =
    ApiResult.Error(message = message.orEmpty(), code = (this as? ParticipantError.Unexpected)?.httpCode, errorData = this)

fun ApiResult.Error.participantError(): ParticipantError =
    errorData as? ParticipantError ?: ParticipantError.Unexpected(code)

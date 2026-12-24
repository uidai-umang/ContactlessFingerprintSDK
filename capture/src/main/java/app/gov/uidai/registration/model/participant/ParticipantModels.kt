package app.gov.uidai.registration.model.participant

import com.google.gson.annotations.SerializedName

/**
 * Body of POST /clf/v1/participants. The only place the face-auth reference ID leaves memory.
 * [toString] is redacted so it can never reach a log by accident.
 */
data class CreateParticipantRequest(
    @SerializedName("participant_id") val participantId: String,
    @SerializedName("reference_id") val referenceId: String
) {
    override fun toString(): String = "CreateParticipantRequest(participantId=$participantId, referenceId=<redacted>)"
}

/**
 * Body of 201 (POST) and 200 (GET). Only participant_id is relied on; any other fields the
 * backend returns are ignored. Never carries the reference ID back to the app.
 */
data class ParticipantResponse(
    @SerializedName("participant_id") val participantId: String? = null
)

/** A participant the app may capture fingers for. */
data class Participant(val participantId: String)

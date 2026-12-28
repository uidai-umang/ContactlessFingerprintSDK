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
 * Body of 201 (POST, participant_id only) and 200 (GET, participant_id plus the same capture
 * progress as /residents/lookup). Nullable because POST leaves the progress fields out.
 * Never carries the reference ID back to the app.
 */
data class ParticipantResponse(
    @SerializedName("participant_id") val participantId: String? = null,
    @SerializedName("capture_mode") val captureMode: String? = null,
    @SerializedName("captured_fingers") val capturedFingers: List<String>? = null,
    @SerializedName("pending_uploads") val pendingUploads: List<String>? = null,
    @SerializedName("total_captured") val totalCaptured: Int? = null,
    @SerializedName("is_complete") val isComplete: Boolean? = null
)

/**
 * A participant the app may capture fingers for, with the backend's capture progress.
 * A new participant (POST) has no progress yet, so the defaults apply.
 */
data class Participant(
    val participantId: String,
    val captureMode: String = "",
    val capturedFingers: List<String> = emptyList(),
    val pendingUploads: List<String> = emptyList(),
    val totalCaptured: Int = 0,
    val isComplete: Boolean = false
)
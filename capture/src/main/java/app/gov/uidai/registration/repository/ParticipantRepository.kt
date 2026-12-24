package app.gov.uidai.registration.repository

import app.gov.uidai.registration.data.remote.network.ApiResult
import app.gov.uidai.registration.model.participant.Participant

/** Errors are [app.gov.uidai.registration.model.participant.ParticipantError] in [ApiResult.Error.errorData]. */
interface ParticipantRepository {

    /** POST /clf/v1/participants. [referenceId] is sent once, here, and never stored. */
    suspend fun createParticipant(participantId: String, referenceId: String): ApiResult<Participant>

    /** GET /clf/v1/participants/{participant_id}. */
    suspend fun getParticipant(participantId: String): ApiResult<Participant>
}

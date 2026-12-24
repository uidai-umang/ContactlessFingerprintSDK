package app.gov.uidai.registration.usecase

import app.gov.uidai.registration.data.remote.network.ApiResult
import app.gov.uidai.registration.model.participant.Participant

interface ParticipantUseCase {

    /** Validates [rawParticipantId], then saves it with the face-auth [referenceId] (POST). */
    suspend fun registerParticipant(rawParticipantId: String, referenceId: String): ApiResult<Participant>

    /** Validates [rawParticipantId], then looks it up (GET). */
    suspend fun findParticipant(rawParticipantId: String): ApiResult<Participant>
}

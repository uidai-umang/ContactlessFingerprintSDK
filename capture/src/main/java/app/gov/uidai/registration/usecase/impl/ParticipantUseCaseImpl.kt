package app.gov.uidai.registration.usecase.impl

import app.gov.uidai.registration.data.remote.network.ApiResult
import app.gov.uidai.registration.model.participant.Participant
import app.gov.uidai.registration.model.participant.ParticipantError
import app.gov.uidai.registration.model.participant.ParticipantId
import app.gov.uidai.registration.model.participant.toApiError
import app.gov.uidai.registration.repository.ParticipantRepository
import app.gov.uidai.registration.usecase.ParticipantUseCase
import javax.inject.Inject

class ParticipantUseCaseImpl @Inject constructor(
    private val participantRepository: ParticipantRepository
) : ParticipantUseCase {

    override suspend fun registerParticipant(rawParticipantId: String, referenceId: String): ApiResult<Participant> {
        val participantId = ParticipantId.normalize(rawParticipantId)
        if (!ParticipantId.isValid(participantId) || referenceId.isBlank()) return ParticipantError.Invalid().toApiError()
        return participantRepository.createParticipant(participantId, referenceId)
    }

    override suspend fun findParticipant(rawParticipantId: String): ApiResult<Participant> {
        val participantId = ParticipantId.normalize(rawParticipantId)
        if (!ParticipantId.isValid(participantId)) return ParticipantError.Invalid().toApiError()
        return participantRepository.getParticipant(participantId)
    }
}

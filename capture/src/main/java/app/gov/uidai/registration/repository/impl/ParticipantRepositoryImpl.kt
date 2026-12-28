package app.gov.uidai.registration.repository.impl

import app.gov.uidai.registration.data.remote.api.ParticipantApi
import app.gov.uidai.registration.data.remote.network.ApiResult
import app.gov.uidai.registration.model.participant.CreateParticipantRequest
import app.gov.uidai.registration.model.participant.Participant
import app.gov.uidai.registration.model.participant.ParticipantError
import app.gov.uidai.registration.model.participant.ParticipantResponse
import app.gov.uidai.registration.model.participant.toApiError
import app.gov.uidai.registration.repository.ParticipantRepository
import retrofit2.Response
import java.io.IOException
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException

/**
 * Maps the participant endpoints to [ParticipantError]. Deliberately not ResponseHandler: that
 * logs exceptions, and nothing about the POST (which carries the reference ID) may be logged.
 */
class ParticipantRepositoryImpl @Inject constructor(
    private val api: ParticipantApi
) : ParticipantRepository {

    override suspend fun createParticipant(participantId: String, referenceId: String): ApiResult<Participant> =
        call(participantId, notFoundAs = ParticipantError.Unexpected(404)) {
            api.createParticipant(CreateParticipantRequest(participantId = participantId, referenceId = referenceId))
        }

    override suspend fun getParticipant(participantId: String): ApiResult<Participant> =
        call(participantId, notFoundAs = ParticipantError.NotFound()) {
            api.getParticipant(participantId)
        }

    private suspend fun call(
        participantId: String,
        notFoundAs: ParticipantError,
        request: suspend () -> Response<ParticipantResponse>
    ): ApiResult<Participant> {
        val response = try {
            request()
        } catch (e: CancellationException) {
            throw e
        } catch (_: IOException) {
            return ParticipantError.Network().toApiError()
        }
        // The error body is not read: it is discarded unparsed (closed), never logged.
        response.errorBody()?.close()
        return when (val code = response.code()) {
            200, 201 -> {
                val body = response.body()
                ApiResult.Success(
                    Participant(
                        // The backend may echo the ID or return an empty body; the ID we sent is authoritative.
                        participantId = body?.participantId?.takeIf { it.isNotBlank() } ?: participantId,
                        captureMode = body?.captureMode.orEmpty(),
                        capturedFingers = body?.capturedFingers.orEmpty(),
                        pendingUploads = body?.pendingUploads.orEmpty(),
                        totalCaptured = body?.totalCaptured ?: 0,
                        isComplete = body?.isComplete ?: false
                    )
                )
            }
            400 -> ParticipantError.Invalid().toApiError()
            404 -> notFoundAs.toApiError()
            409 -> ParticipantError.AlreadyExists().toApiError()
            else -> ParticipantError.Unexpected(code).toApiError()
        }
    }
}
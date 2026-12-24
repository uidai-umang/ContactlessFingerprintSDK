package app.gov.uidai.registration.data.remote.api

import app.gov.uidai.registration.model.participant.CreateParticipantRequest
import app.gov.uidai.registration.model.participant.ParticipantResponse
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path

/** CLF backend participants. Called on the main client (operator JWT, refresh on 401). */
interface ParticipantApi {

    /** 201 created, 409 participant_id exists, 400 invalid. */
    @POST(Urls.PARTICIPANTS)
    suspend fun createParticipant(@Body request: CreateParticipantRequest): Response<ParticipantResponse>

    /** 200 found, 404 not found. */
    @GET(Urls.PARTICIPANT_BY_ID)
    suspend fun getParticipant(@Path("participant_id") participantId: String): Response<ParticipantResponse>
}

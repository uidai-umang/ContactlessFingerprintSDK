package app.gov.uidai.registration.participant

import app.gov.uidai.registration.data.remote.api.ParticipantApi
import app.gov.uidai.registration.data.remote.network.ApiResult
import app.gov.uidai.registration.model.participant.CreateParticipantRequest
import app.gov.uidai.registration.model.participant.ParticipantError
import app.gov.uidai.registration.model.participant.ParticipantResponse
import app.gov.uidai.registration.model.participant.participantError
import app.gov.uidai.registration.repository.impl.ParticipantRepositoryImpl
import kotlinx.coroutines.runBlocking
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response
import java.io.IOException
import java.net.SocketTimeoutException

class ParticipantRepositoryImplTest {

    /** Each call returns [next] (or throws it, if it is an exception). */
    private class FakeParticipantApi(var next: () -> Response<ParticipantResponse>) : ParticipantApi {
        val created = mutableListOf<CreateParticipantRequest>()
        val fetched = mutableListOf<String>()

        override suspend fun createParticipant(request: CreateParticipantRequest): Response<ParticipantResponse> {
            created += request
            return next()
        }

        override suspend fun getParticipant(participantId: String): Response<ParticipantResponse> {
            fetched += participantId
            return next()
        }
    }

    private fun error(code: Int): Response<ParticipantResponse> =
        Response.error(code, """{"message":"x"}""".toResponseBody())

    private fun errorOf(result: ApiResult<*>): ParticipantError = (result as ApiResult.Error).participantError()

    @Test fun post201IsSuccessAndSendsBothFields() = runBlocking {
        val api = FakeParticipantApi { Response.success(201, ParticipantResponse("P-1")) }

        val result = ParticipantRepositoryImpl(api).createParticipant("P-1", "REF-9")

        assertEquals("P-1", (result as ApiResult.Success).data.participantId)
        assertEquals(listOf(CreateParticipantRequest("P-1", "REF-9")), api.created)
    }

    @Test fun successWithEmptyBodyKeepsTheSentId() = runBlocking {
        val api = FakeParticipantApi { Response.success(201, ParticipantResponse(null)) }
        val result = ParticipantRepositoryImpl(api).createParticipant("P-1", "REF-9")
        assertEquals("P-1", (result as ApiResult.Success).data.participantId)
    }

    @Test fun post409IsAlreadyExists() = runBlocking {
        val result = ParticipantRepositoryImpl(FakeParticipantApi { error(409) }).createParticipant("P-1", "REF")
        assertTrue(errorOf(result) is ParticipantError.AlreadyExists)
    }

    @Test fun post400IsInvalid() = runBlocking {
        val result = ParticipantRepositoryImpl(FakeParticipantApi { error(400) }).createParticipant("P-1", "REF")
        assertTrue(errorOf(result) is ParticipantError.Invalid)
    }

    @Test fun get200IsSuccess() = runBlocking {
        val api = FakeParticipantApi { Response.success(200, ParticipantResponse("P-2")) }
        val result = ParticipantRepositoryImpl(api).getParticipant("P-2")
        assertEquals("P-2", (result as ApiResult.Success).data.participantId)
        assertEquals(listOf("P-2"), api.fetched)
    }

    @Test fun get404IsNotFound() = runBlocking {
        val result = ParticipantRepositoryImpl(FakeParticipantApi { error(404) }).getParticipant("P-2")
        assertTrue(errorOf(result) is ParticipantError.NotFound)
    }

    @Test fun post404IsUnexpectedNotNotFound() = runBlocking {
        val error = errorOf(ParticipantRepositoryImpl(FakeParticipantApi { error(404) }).createParticipant("P", "R"))
        assertTrue(error is ParticipantError.Unexpected)
        assertEquals(404, (error as ParticipantError.Unexpected).httpCode)
    }

    @Test fun ioFailuresAreNetwork() = runBlocking {
        for (e in listOf(IOException("offline"), SocketTimeoutException("slow"))) {
            val api = FakeParticipantApi { throw e }
            assertTrue(errorOf(ParticipantRepositoryImpl(api).createParticipant("P", "R")) is ParticipantError.Network)
            assertTrue(errorOf(ParticipantRepositoryImpl(api).getParticipant("P")) is ParticipantError.Network)
        }
    }

    @Test fun otherStatusesAreUnexpectedWithTheirCode() = runBlocking {
        for (code in listOf(401, 403, 500, 503)) {
            val error = errorOf(ParticipantRepositoryImpl(FakeParticipantApi { error(code) }).getParticipant("P"))
            assertTrue("$code", error is ParticipantError.Unexpected)
            assertEquals(code, (error as ParticipantError.Unexpected).httpCode)
        }
    }

    @Test fun errorsNeverCarryTheReferenceId() = runBlocking {
        for (code in listOf(400, 404, 409, 500)) {
            val result = ParticipantRepositoryImpl(FakeParticipantApi { error(code) })
                .createParticipant("P-1", "SECRET-REF") as ApiResult.Error
            assertFalse(result.message.contains("SECRET-REF"))
            assertFalse(result.errorData.toString().contains("SECRET-REF"))
        }
    }

    @Test fun requestToStringRedactsTheReferenceId() {
        val text = CreateParticipantRequest("P-1", "SECRET-REF").toString()
        assertFalse(text.contains("SECRET-REF"))
        assertTrue(text.contains("P-1"))
    }
}

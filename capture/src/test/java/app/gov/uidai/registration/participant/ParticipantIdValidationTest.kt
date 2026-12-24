package app.gov.uidai.registration.participant

import app.gov.uidai.registration.data.remote.network.ApiResult
import app.gov.uidai.registration.model.participant.Participant
import app.gov.uidai.registration.model.participant.ParticipantError
import app.gov.uidai.registration.model.participant.ParticipantId
import app.gov.uidai.registration.model.participant.participantError
import app.gov.uidai.registration.repository.ParticipantRepository
import app.gov.uidai.registration.ui.participant.ParticipantIdUiState
import app.gov.uidai.registration.usecase.impl.ParticipantUseCaseImpl
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ParticipantIdValidationTest {

    @Test fun acceptsLettersDigitsUnderscoreAndHyphenUpTo64() {
        for (ok in listOf("a", "Z", "0", "_", "-", "P-001_ab", "abcXYZ019_-", "a".repeat(64))) {
            assertTrue(ok, ParticipantId.isValid(ok))
        }
    }

    @Test fun rejectsEmptyTooLongAndOtherCharacters() {
        val bad = listOf(
            "", "a".repeat(65), " ", "a b", "a.b", "a/b", "a@b", "ä", "١٢", "a\n", "../x", "p%20", "a+b", "日本"
        )
        for (value in bad) assertFalse(value, ParticipantId.isValid(value))
    }

    @Test fun normalizeTrimsOnly() {
        assertEquals("P-1", ParticipantId.normalize("  P-1 "))
        assertEquals("P 1", ParticipantId.normalize("P 1"))
    }

    @Test fun uiStateGatesSubmitAndShowsFormatErrorOnlyAfterTyping() {
        assertFalse(ParticipantIdUiState().canSubmit)
        assertNull(ParticipantIdUiState().formatError)
        assertTrue(ParticipantIdUiState(input = " P-1 ").canSubmit)
        assertEquals("P-1", ParticipantIdUiState(input = " P-1 ").normalized)
        assertFalse(ParticipantIdUiState(input = "P 1").canSubmit)
        assertTrue(ParticipantIdUiState(input = "P 1").formatError != null)
        assertFalse(ParticipantIdUiState(input = "P-1", isSubmitting = true).canSubmit)
    }

    private class RecordingRepository : ParticipantRepository {
        val calls = mutableListOf<String>()
        override suspend fun createParticipant(participantId: String, referenceId: String): ApiResult<Participant> {
            calls += "create:$participantId"
            return ApiResult.Success(Participant(participantId))
        }
        override suspend fun getParticipant(participantId: String): ApiResult<Participant> {
            calls += "get:$participantId"
            return ApiResult.Success(Participant(participantId))
        }
    }

    @Test fun useCaseRejectsInvalidIdsBeforeAnyCall() = runBlocking {
        val repo = RecordingRepository()
        val useCase = ParticipantUseCaseImpl(repo)

        val create = useCase.registerParticipant("bad id", "REF") as ApiResult.Error
        val find = useCase.findParticipant("a".repeat(65)) as ApiResult.Error
        val noReference = useCase.registerParticipant("P-1", " ") as ApiResult.Error

        assertTrue(create.participantError() is ParticipantError.Invalid)
        assertTrue(find.participantError() is ParticipantError.Invalid)
        assertTrue(noReference.participantError() is ParticipantError.Invalid)
        assertTrue(repo.calls.isEmpty())
    }

    @Test fun useCaseSendsTheTrimmedId() = runBlocking {
        val repo = RecordingRepository()
        ParticipantUseCaseImpl(repo).registerParticipant(" P-1 ", "REF")
        ParticipantUseCaseImpl(repo).findParticipant("P-2\t")
        assertEquals(listOf("create:P-1", "get:P-2"), repo.calls)
    }
}

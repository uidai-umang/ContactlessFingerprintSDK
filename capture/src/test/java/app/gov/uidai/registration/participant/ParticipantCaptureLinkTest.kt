package app.gov.uidai.registration.participant

import app.gov.uidai.registration.data.remote.network.MultipartHelper
import app.gov.uidai.registration.data.remote.network.SensitiveRequests
import app.gov.uidai.registration.model.capture.CaptureRequest
import okhttp3.RequestBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ParticipantCaptureLinkTest {

    private fun request(participantId: String = "", residentId: String = "") = CaptureRequest(
        residentPseudonymId = residentId,
        participantId = participantId,
        operatorId = "op",
        captureMode = "SEQUENTIAL",
        fingerType = "LEFT_THUMB",
        hand = "LEFT",
        imageBytes = ByteArray(1),
        encryptedSessionKey = "k",
        iv = "iv",
        hmac = "h",
        thumbprint = "t"
    )

    private fun RequestBody.text() = Buffer().also { writeTo(it) }.readUtf8()

    @Test fun singleUploadCarriesParticipantId() {
        val parts = MultipartHelper.buildMetadataParts(request(participantId = "P-1"))
        assertEquals("P-1", parts.getValue("participant_id").text())
        assertEquals("", parts.getValue("resident_pseudonym_id").text())
    }

    @Test fun legacyResidentUploadIsUnchanged() {
        val parts = MultipartHelper.buildMetadataParts(request(residentId = "R-1"))
        assertFalse(parts.containsKey("participant_id"))
        assertEquals("R-1", parts.getValue("resident_pseudonym_id").text())
    }

    @Test fun batchUploadCarriesIndexedParticipantId() {
        val parts = MultipartHelper.buildBatchMetadataParts(listOf(request(participantId = "P-1"), request(participantId = "P-1")))
        assertEquals("P-1", parts.getValue("participant_id_0").text())
        assertEquals("P-1", parts.getValue("participant_id_1").text())
    }

    @Test fun onlyThePostOfParticipantsIsSensitive() {
        assertTrue(SensitiveRequests.isSensitive("POST", "/clf/v1/participants"))
        assertTrue(SensitiveRequests.isSensitive("POST", "/api/clf/v1/participants/"))
        assertFalse(SensitiveRequests.isSensitive("GET", "/clf/v1/participants/P-1"))
        assertFalse(SensitiveRequests.isSensitive("POST", "/clf/v1/captures"))
        assertFalse(SensitiveRequests.isSensitive("POST", "/clf/v1/participants/P-1"))
    }
}

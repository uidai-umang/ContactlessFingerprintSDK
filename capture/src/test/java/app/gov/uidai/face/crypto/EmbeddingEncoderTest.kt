package app.gov.uidai.face.crypto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class EmbeddingEncoderTest {

    private val embedding = FloatArray(512) { (it - 256) / 512f }

    @Test fun blobIs2112BytesWithHeader() {
        val blob = GatewayCrypto.unb64(EmbeddingEncoder.encode(embedding))
        assertEquals(2112, blob.size)
        val header = String(blob.copyOfRange(0, 64), Charsets.US_ASCII)
        assertEquals(EmbeddingEncoder.HEADER, header)
        assertEquals("FIE0001000101000000002048" + "0".repeat(39), header)
    }

    @Test fun floatsAreLittleEndianAfterHeader() {
        val blob = GatewayCrypto.unb64(EmbeddingEncoder.encode(embedding))
        val floats = ByteBuffer.wrap(blob, 64, 2048).order(ByteOrder.LITTLE_ENDIAN)
        for (expected in embedding) assertEquals(expected, floats.float, 0f)
    }

    @Test fun encodingIsNoWrap() {
        assertFalse(EmbeddingEncoder.encode(embedding).contains('\n'))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsWrongLength() {
        EmbeddingEncoder.encode(FloatArray(511))
    }
}

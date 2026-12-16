package app.gov.uidai.face.crypto

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Port of Mitra getEmbeddingsInBytes: 64-byte ASCII header + 512 float32 LE, Base64. */
object EmbeddingEncoder {
    const val HEADER = "FIE0001000101000000002048000000000000000000000000000000000000000"
    const val SIZE = 512

    fun encode(embedding: FloatArray): String {
        require(embedding.size == SIZE) { "embedding must be $SIZE floats, was ${embedding.size}" }
        val header = HEADER.toByteArray(Charsets.US_ASCII)
        val buf = ByteBuffer.allocate(header.size + SIZE * 4).order(ByteOrder.LITTLE_ENDIAN)
        buf.put(header)
        embedding.forEach { buf.putFloat(it) }
        return GatewayCrypto.b64(buf.array())
    }
}
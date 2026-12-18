package app.gov.uidai.face.pid

import app.gov.uidai.face.crypto.EmbeddingEncoder
import app.gov.uidai.face.crypto.GatewayCrypto
import app.gov.uidai.face.crypto.PidCipher
import app.gov.uidai.face.embedding.FaceLandmarks
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.spec.MGF1ParameterSpec
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.OAEPParameterSpec
import javax.crypto.spec.PSource
import javax.crypto.spec.SecretKeySpec

class PidBuilderTest {

    private val ts = "2026-12-18T10:20:30"   // 19 bytes, Mitra formatToISO8601DateFormat shape
    private val txnId = "11111111-2222-3333-4444-555555555555"
    private val ci = "20991231"
    private val embedding = FloatArray(512) { if (it % 2 == 0) 0.04f else -0.04f }
    private val header = PidHeader("in.gov.uidai.facerd.nonprod", "1.3.2", "0000abcdef012345", "Android", "34")
    private val keyPair: KeyPair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()

    private fun buildPid(): String =
        PidBuilder(PidCipher(keyPair.public, ci)).build(embedding, header, staging = true, txnId = txnId, ts = ts)

    private fun pidJson(): JsonObject {
        val outer = buildPid()
        return JsonParser.parseString(String(GatewayCrypto.unb64(outer), Charsets.UTF_8)).asJsonObject
    }

    /**
     * Golden: output of Mitra's own model classes (CaptureRdRequest, CaptureRequest parsed from
     * generateFaceRDRequest()'s XML by Jackson 2.15.2, serialised by Gson 2.10.1) with the same
     * placeholder values. Pins field names, order, int defaults, null dropping and '=' escaping.
     */
    @Test fun jsonLayoutMatchesMitraGolden() {
        val request = CaptureRdRequest(
            header = PidHeader("APPID", "1.3.2", "DEVICEID", "Android", "34"),
            pidOptions = PidBuilder.pidOptions(staging = true, txnId = "TXN"),
            sKey = Skey("CI", "SKEY=="),
            hmac = "HMAC=",
            data = Data("J", "DATA+/=")
        )
        assertEquals(MITRA_GOLDEN, Gson().toJson(request))
        assertEquals(
            """{"timestamp":"2026-12-18T10:20:30","embedding":"EMB+/"}""",
            Gson().toJson(FaceData(timeStamp = ts, embedding = "EMB+/"))
        )
    }

    @Test fun topLevelKeysInMitraOrder() {
        assertEquals(
            listOf(
                "header", "pidOptions", "sKey", "hmac", "data", "isOAEPEnabled", "captureMetaInfo",
                "checkForLiveness", "computeEmbedding", "audit", "livenessCheckPassed"
            ),
            pidJson().keySet().toList()
        )
    }

    @Test fun hardcodedFlagsHeaderAndPidOptions() {
        val json = pidJson()
        assertTrue(json["isOAEPEnabled"].asBoolean)
        assertEquals("auditData", json["captureMetaInfo"].asString)
        assertFalse(json["checkForLiveness"].asBoolean)
        assertFalse(json["computeEmbedding"].asBoolean)
        assertFalse(json["audit"].asBoolean)
        assertTrue(json["livenessCheckPassed"].asBoolean)
        assertEquals(ci, json["sKey"].asJsonObject["ci"].asString)
        assertEquals("J", json["data"].asJsonObject["type"].asString)

        val h = json["header"].asJsonObject
        assertEquals(listOf("appId", "appVer", "deviceId", "deviceOs", "deviceOsVer"), h.keySet().toList())
        assertEquals("1.3.2", h["appVer"].asString)

        val po = json["pidOptions"].asJsonObject
        assertEquals("S", po["env"].asString)
        val opts = po["opts"].asJsonObject
        assertEquals(3, opts["pType"].asInt)
        assertEquals(1, opts["pCount"].asInt)
        assertEquals("2.0", opts["pidVer"].asString)
        val params = po["custOpts"].asJsonObject["param"].asJsonArray.map {
            it.asJsonObject["name"].asString to it.asJsonObject["value"].asString
        }
        assertEquals(
            listOf(
                "txnId" to txnId, "purpose" to "auth", "language" to "en",
                "cameraUsage" to "B", "auaCode" to "000", "auaName" to "UIDAI"
            ),
            params
        )
        assertEquals("P", PidBuilder.pidOptions(staging = false, txnId = txnId).env)
    }

    @Test fun nullFieldsAreDropped() {
        val po = pidJson()["pidOptions"].asJsonObject
        assertFalse(po.has("demo"))
        assertFalse(po.has("bioData"))
        val faceData = Gson().toJson(FaceData(timeStamp = ts, embedding = "E"))
        assertFalse(faceData.contains("images"))
        assertFalse(faceData.contains("rawImage"))
        assertFalse(faceData.contains("null"))
    }

    @Test fun outerIsBase64Default() {
        val outer = buildPid()
        assertTrue(outer.endsWith("\n"))
        val lines = outer.trimEnd('\n').split('\n')
        assertTrue(lines.size > 1)
        assertTrue(lines.dropLast(1).all { it.length == 76 })
    }

    @Test fun encryptDecryptRoundTrip() {
        val json = pidJson()
        val tsBytes = ts.toByteArray(Charsets.UTF_8)
        val iv = tsBytes.copyOfRange(tsBytes.size - 12, tsBytes.size)
        val aad = tsBytes.copyOfRange(tsBytes.size - 16, tsBytes.size)

        // sKey: RSA-OAEP SHA-256 / MGF1-SHA-256, label = IV
        val sessionKey = Cipher.getInstance("RSA/ECB/OAEPPadding").run {
            init(
                Cipher.DECRYPT_MODE, keyPair.private,
                OAEPParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA256, PSource.PSpecified(iv))
            )
            doFinal(GatewayCrypto.unb64(json["sKey"].asJsonObject["value"].asString))
        }
        assertEquals(32, sessionKey.size)

        // data: 19-byte timestamp prefix || GCM(IV, AAD)
        val data = GatewayCrypto.unb64(json["data"].asJsonObject["value"].asString)
        assertArrayEquals(tsBytes, data.copyOfRange(0, 19))
        val faceDataJson = gcmDecrypt(sessionKey, data.copyOfRange(19, data.size), iv, aad)
        assertEquals(
            """{"timestamp":"$ts","embedding":"${EmbeddingEncoder.encode(embedding)}"}""",
            String(faceDataJson, Charsets.UTF_8)
        )

        // hmac: GCM(IV, AAD) of SHA-256(faceData), NO timestamp prefix
        val hmac = gcmDecrypt(sessionKey, GatewayCrypto.unb64(json["hmac"].asString), iv, aad)
        assertArrayEquals(GatewayCrypto.sha256(faceDataJson), hmac)
    }

    @Test fun ivAndAadComeFromTheTimestamp() {
        val tsBytes = ts.toByteArray(Charsets.UTF_8)
        assertEquals(19, tsBytes.size)
        assertArrayEquals("-18T10:20:30".toByteArray(), GatewayCrypto.ivOf(ts))

        val json = pidJson()
        val sessionKey = Cipher.getInstance("RSA/ECB/OAEPPadding").run {
            init(
                Cipher.DECRYPT_MODE, keyPair.private,
                OAEPParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA256, PSource.PSpecified(GatewayCrypto.ivOf(ts)))
            )
            doFinal(GatewayCrypto.unb64(json["sKey"].asJsonObject["value"].asString))
        }
        val hmac = GatewayCrypto.unb64(json["hmac"].asString)
        val iv = "-18T10:20:30".toByteArray()
        val aad = "6-12-18T10:20:30".toByteArray()
        assertNotNull(gcmDecrypt(sessionKey, hmac, iv, aad))
        // Wrong AAD (or none) must fail authentication: AAD really is the last 16 bytes.
        assertTagFails { gcmDecrypt(sessionKey, hmac, iv, "6-12-18T10:20:31".toByteArray()) }
        assertTagFails { gcmDecrypt(sessionKey, hmac, iv, null) }
        // A different timestamp gives a different IV.
        assertTagFails { gcmDecrypt(sessionKey, hmac, GatewayCrypto.ivOf("2026-12-18T10:20:31"), aad) }
    }

    @Test fun landmarksParseRequiresAllSixParts() {
        val full = """{"leftEye":{"leftEyeX":1.0,"leftEyeY":2.0},"rightEye":{"rightEyeX":3.0,"rightEyeY":4.0},
            |"noseBase":{"noseBaseX":5.0,"noseBaseY":6.0},"mouthLeft":{"mouthLeftX":7.0,"mouthLeftY":8.0},
            |"mouthRight":{"mouthRightX":9.0,"mouthRightY":10.0},"mouthBottom":{"mouthBottomX":11.0,"mouthBottomY":12.0}}""".trimMargin()
        assertEquals(3.0, FaceLandmarks.parse(full)!!.rightEye!!.rightEyeX, 0.0)
        assertNull(FaceLandmarks.parse(full.replace(""","mouthBottom":{"mouthBottomX":11.0,"mouthBottomY":12.0}""", "")))
        assertNull(FaceLandmarks.parse("not json"))
        assertNull(FaceLandmarks.parse(""))
    }

    private fun gcmDecrypt(key: ByteArray, ct: ByteArray, iv: ByteArray, aad: ByteArray?): ByteArray =
        Cipher.getInstance("AES/GCM/NoPadding").run {
            init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
            if (aad != null) updateAAD(aad)
            doFinal(ct)
        }

    private fun assertTagFails(block: () -> Unit) {
        try {
            block()
            throw AssertionError("expected AEADBadTagException")
        } catch (expected: AEADBadTagException) {
        }
    }

    private companion object {
        // Gson's default HTML-escaping writes '=' as the six characters backslash-u-0-0-3-d,
        // exactly as Mitra's PID does; built at runtime so no tool or compiler can unescape it.
        val ESCAPED_EQ = '\\' + "u003d"

        val MITRA_GOLDEN = MITRA_GOLDEN_TEMPLATE.replace("<EQ>", ESCAPED_EQ)

        const val MITRA_GOLDEN_TEMPLATE =
            """{"header":{"appId":"APPID","appVer":"1.3.2","deviceId":"DEVICEID","deviceOs":"Android","deviceOsVer":"34"},""" +
                """"pidOptions":{"ver":"1.0","env":"S","opts":{"fCount":0,"fType":0,"iCount":0,"iType":0,"pCount":1,"pType":3,""" +
                """"format":0,"pidVer":"2.0","timeout":0,"otp":"","wadh":"","posh":""},"custOpts":{"param":[""" +
                """{"name":"txnId","value":"TXN"},{"name":"purpose","value":"auth"},{"name":"language","value":"en"},""" +
                """{"name":"cameraUsage","value":"B"},{"name":"auaCode","value":"000"},{"name":"auaName","value":"UIDAI"}]}},""" +
                """"sKey":{"ci":"CI","value":"SKEY<EQ><EQ>"},"hmac":"HMAC<EQ>","data":{"type":"J","value":"DATA+/<EQ>"},""" +
                """"isOAEPEnabled":true,"captureMetaInfo":"auditData","checkForLiveness":false,"computeEmbedding":false,""" +
                """"audit":false,"livenessCheckPassed":true}"""
    }
}

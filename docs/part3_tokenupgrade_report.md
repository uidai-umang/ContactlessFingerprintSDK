# Part 3: face auth / TOKENUPGRADE report

Date: 2026-12-18 · Branch: `feature/face_auth` · Reference: Mitra `docs/tokenupgrade_report.md` (read in full). Mitra was only read and copied from; nothing in it was modified.

**Redactions:** this report contains no UID, mobile, OTP, tokens, keys, embeddings or images. The only certificate details are subjects, dates and fingerprints; no PEM bodies are included.

## 1. What was built

`FaceAuthUseCase.authenticate(uid, FaceCaptureResult.Captured): ApiResult<FaceAuthResult>`:

| Step | Class | Mitra source ported |
|---|---|---|
| Liveness | `FaceCaptureContract` (`livenessFailed`) | `FaceAuthActivity.kt:1059` |
| Landmarks | `FaceLandmarks.parse(keyJson)` | `FaceAuthViewModel.extractLandmarkFromString` |
| Image | `Base64.DEFAULT` → `BitmapFactory` | `processFaceImage` |
| Align | `FaceAligner.align` | `utils/Utils.kt getFaceCroppedImg` / `getMatrix` |
| Embed | `FaceEmbedder.init()` (awaited) + `embed()` | `FaceNetLite`, `Embedding.getEmbeddingForFaceCroppedImage`, `CryptoUtils.loadModelFile` |
| PID | `PidBuilder.build` + existing `PidCipher`, `EmbeddingEncoder` | `generateCreatePidRequest`, `CaptureRequestHandler` |
| TOKENUPGRADE | `FaceAuthRepository.tokenUpgrade` | `createSessionTokenUpgradeRequest`, `sendTokenUpgradeRequest` |
| Hook | `DashboardViewModel.authenticateFace` | n/a (debug harness, `FACE_TEST_UID`) |

### Already in place (no change needed)
- **Proto:** `TokenUpgradeRequestPayload` (`uid=1, deviceId=2, pidRequest=3, vid=4, isMinor=5`) and `TokenUpgradeResponsePayload` (`sessionToken=1, refreshToken=2, tokenType=3, uid=4`) were already in `apisecurityservice.proto` and match report §7b field for field.
- **`GatewayAction.TOKEN_UPGRADE`** already maps to `"TOKENUPGRADE"` with `Grant.SESSION`, so the header is Bearer L0 `sessionToken`.
- **Staging FaceRD PEM:** `GatewayCerts.PID_STAGING` is already byte-identical to Mitra's **active** `ENCRYPTION_CERTIFICATE` in `CaptureRequestHandler.kt` (`OU=AuthStaging25082025`, SHA-256 `E0:42:B9:09:…:FF:A4`), not the commented-out `AuthStaging11082030`. `PID_PROD` equals Mitra's active prod cert (SHA-256 `B3:68:47:FA:…:63:9C`); it now carries a TODO.
- **TFLite** is already `2.17.0`, the version Mitra uses.
- **`EmbeddingEncoder`** (64-byte header + 512 float32 LE = 2112 bytes) and **`PidCipher`** (inner AES-GCM + RSA-OAEP layer) were reused as is.

### PID wire format: verified against Mitra's real output
Report §6d only *inferred* that empty XML int attributes become `0`. To pin the exact JSON, I compiled Mitra's own `models/createpid` classes in a scratch harness against its exact Jackson 2.15.2 and Gson 2.10.1 jars (from the Gradle cache). I fed them the verbatim `generateFaceRDRequest()` XML with placeholder values. The result, now the golden string in `PidBuilderTest.jsonLayoutMatchesMitraGolden`, confirms:
- `opts` ints are `0`, `otp`/`wadh`/`posh` are `""`, `pidVer` is `"2.0"`, and `pType=3`/`pCount=1` come after the override;
- `demo`, `bioData`, `images` and `rawImage` are dropped (null);
- top-level key order is `header, pidOptions, sKey, hmac, data, isOAEPEnabled, captureMetaInfo, checkForLiveness, computeEmbedding, audit, livenessCheckPassed`;
- default `Gson()` HTML-escapes `=` (Base64 padding) as `\u003d`, which our builder reproduces.

## 2. Binary files added

| File | Bytes | SHA-256 (prefix) | Source / note |
|---|---|---|---|
| `local-repo/com/uidai/opencv/3.4.3/opencv-3.4.3.aar` | 135,398 | `1de0e177a605accd` | Mitra `opencv/openCVLibrary343-releaseInternal.aar` (Java wrapper, no `.so`). |
| `local-repo/com/uidai/opencv/3.4.3/opencv-3.4.3.pom` | 431 | `text (diff below)` | Minimal POM, like facerd 1.0.1. |
| `capture/src/main/jniLibs/arm64-v8a/libopencv_java3.so` | 18,233,328 | `fe4f1fc9f9deefe1` | Mitra `registration/…/jniLibs`; LOAD alignment 0x10000 (16 KB-page safe). |
| `capture/src/main/jniLibs/armeabi-v7a/libopencv_java3.so` | 11,194,476 | `d05136b5f6a915da` | Mitra `registration/…/jniLibs`. |
| `capture/src/main/assets/embedding_model_v002.txt` | 24,348,752 | `527d7c7033454fd9` | Mitra `embedding/src/main/assets` (AES-GCM ciphertext). |

Each binary was checked with `cmp` to be byte-identical to its Mitra source. `libopencv_java3.so` depends only on system libraries (`libdl`, `libm`, `liblog`, `libjnigraphics`, `libz`, `libc`), so it can't clash with another `libc++_shared`. Together they add about 29 MB of native code and a 24 MB model to the APK. The model is stored uncompressed because `:app` sets `noCompress += "txt"`.

## 3. Changed files

| File | Status | Reason |
|---|---|---|
| `capture/build.gradle.kts` | modified | Add `com.uidai:opencv:3.4.3@aar` (Mitra's OpenCV 3.4.3 Java wrapper). |
| `capture/src/main/java/app/gov/uidai/face/embedding/OpenCvLoader.kt` | new | Loads `libopencv_java3.so` once via `OpenCVLoader.initDebug()`; a failure is `OpenCvNotLoaded`. |
| `capture/src/main/java/app/gov/uidai/face/embedding/FaceLandmarks.kt` | new | Parses `keyJson` (same shape as Mitra `LandMark`); null unless all six parts are present. |
| `capture/src/main/java/app/gov/uidai/face/embedding/FaceAligner.kt` | new | Exact port of `getFaceCroppedImg` / `getMatrix` (ArcFace template ×300/112, `estimateAffinePartial2D`, `warpAffine` 300×300). |
| `capture/src/main/java/app/gov/uidai/face/embedding/FaceEmbedder.kt` | new | Port of `FaceNetLite` + `Embedding`: awaited suspend `init()`, AES-GCM model decrypt, 112×112 RGB NHWC, flip-average, L2, typed errors. |
| `capture/src/main/java/app/gov/uidai/face/model/FaceAuthError.kt` | new | Typed `FaceAuthException`s with loggable `code`s; messages never carry sensitive data. |
| `capture/src/main/java/app/gov/uidai/face/model/FaceAuthResult.kt` | new | TOKENUPGRADE success result (tokens stay in `FaceSecureStore`). |
| `capture/src/main/java/app/gov/uidai/face/pid/PidModels.kt` | new | Gson mirrors of Mitra `models/createpid`, same field names and order. |
| `capture/src/main/java/app/gov/uidai/face/pid/PidBuilder.kt` | new | Builds the CaptureRdRequest JSON (report §6) from one timestamp and wraps it in Base64.DEFAULT. |
| `capture/src/main/java/app/gov/uidai/face/crypto/PidCipher.kt` | modified | Internal `(publicKey, ci)` constructor so tests can encrypt with a generated RSA key; wire output unchanged. |
| `capture/src/main/java/app/gov/uidai/face/crypto/GatewayCerts.kt` | modified | TODO on `PID_PROD` (expired cert; confirm with backend). Comment only; shown with `-U0` so no PEM body is reproduced. |
| `capture/src/main/java/app/gov/uidai/face/capture/ModelKeyStore.kt` | modified | `read()`: Base64-decoded model key + IV for `FaceEmbedder`. |
| `capture/src/main/java/app/gov/uidai/face/capture/FaceCaptureContract.kt` | modified | `Captured.livenessFailed` = Mitra's `livenessMessage == getString(R.string.liveness_failed)`. |
| `capture/src/main/java/app/gov/uidai/face/repository/FaceAuthRepository.kt` | modified | Add `tokenUpgrade(uid, pidRequest)`. |
| `capture/src/main/java/app/gov/uidai/face/repository/impl/FaceAuthRepositoryImpl.kt` | modified | TOKENUPGRADE (`isMinor=false`, Bearer L0); store L1 tokens on success, clear on error; no `dbg()` logging. |
| `capture/src/main/java/app/gov/uidai/face/usecase/FaceAuthUseCase.kt` | new | Use-case interface. |
| `capture/src/main/java/app/gov/uidai/face/usecase/impl/FaceAuthUseCaseImpl.kt` | new | Chains liveness → landmarks → align → embed → PID → TOKENUPGRADE; returns `ApiResult`. |
| `capture/src/main/java/app/gov/uidai/face/di/FaceBindingModule.kt` | modified | Bind `FaceAuthUseCase`. |
| `capture/src/main/java/app/gov/uidai/face/di/FaceGatewayModule.kt` | modified | Debug Chucker / `FaceGwHttp` now redact `Authorization` (the L0 token would otherwise be logged for TOKENUPGRADE). |
| `capture/src/main/java/app/gov/uidai/registration/ui/dashboard/DashboardViewModel.kt` | modified | `authenticateFace()` with `FACE_TEST_UID`; logs only status / error code / requestId (tag `FaceAuth`). |
| `capture/src/main/java/app/gov/uidai/registration/ui/dashboard/DashboardRoute.kt` | modified | Call `authenticateFace()` after Face Capture returns `Captured`. |
| `capture/src/test/java/app/gov/uidai/face/crypto/EmbeddingEncoderTest.kt` | new | Blob length 2112, header, little-endian floats, NO_WRAP, wrong size rejected. |
| `capture/src/test/java/app/gov/uidai/face/pid/PidBuilderTest.kt` | new | Mitra golden JSON, key order, flags, null-dropping, Base64.DEFAULT, encrypt→decrypt round-trip, IV/AAD from the timestamp, landmark parsing. |
| `Decisions.md` | modified | Part 3 entry, including the expired-cert note. |
| `docs/part3_tokenupgrade_report.md` | new | This report. |

### Diffs

All text diffs are complete (`git diff`, or `git diff --no-index /dev/null <file>` for new files). The one exception is `GatewayCerts.kt`, shown with `-U0` so the surrounding certificate lines aren't reproduced; its change is two comment lines.

#### `capture/build.gradle.kts`

```diff
diff --git a/capture/build.gradle.kts b/capture/build.gradle.kts
index ca6a42c..18ad1e4 100644
--- a/capture/build.gradle.kts
+++ b/capture/build.gradle.kts
@@ -237,6 +237,8 @@ dependencies {
     // Face capture (Mitra faceRdModule AAR, served from /local-repo)
     implementation("com.uidai:facerd:1.0.1@aar")
     implementation(project(":facerd-compat"))
+    // Face auth alignment (Mitra's openCVLibrary343 Java wrapper; libopencv_java3.so in src/main/jniLibs)
+    implementation("com.uidai:opencv:3.4.3@aar")
     implementation(libs.mlkit.face.detection)
     implementation(libs.guava)
 }
```

#### `capture/src/main/java/app/gov/uidai/face/embedding/OpenCvLoader.kt`

```diff
diff --git a/capture/src/main/java/app/gov/uidai/face/embedding/OpenCvLoader.kt b/capture/src/main/java/app/gov/uidai/face/embedding/OpenCvLoader.kt
new file mode 100644
index 0000000..00389e7
--- /dev/null
+++ b/capture/src/main/java/app/gov/uidai/face/embedding/OpenCvLoader.kt
@@ -0,0 +1,25 @@
+package app.gov.uidai.face.embedding
+
+import app.gov.uidai.face.model.FaceAuthException
+import org.opencv.android.OpenCVLoader
+import javax.inject.Inject
+import javax.inject.Singleton
+
+/**
+ * Loads libopencv_java3.so (src/main/jniLibs) once. Mitra falls back to OpenCV Manager
+ * (initAsync); we don't ship it, so a failed load is a typed error.
+ */
+@Singleton
+class OpenCvLoader @Inject constructor() {
+
+    @Volatile private var loaded = false
+
+    @Synchronized
+    fun ensureLoaded() {
+        if (loaded) return
+        if (!OpenCVLoader.initDebug()) throw FaceAuthException.OpenCvNotLoaded()
+        loaded = true
+    }
+
+    val isLoaded: Boolean get() = loaded
+}
```

#### `capture/src/main/java/app/gov/uidai/face/embedding/FaceLandmarks.kt`

```diff
diff --git a/capture/src/main/java/app/gov/uidai/face/embedding/FaceLandmarks.kt b/capture/src/main/java/app/gov/uidai/face/embedding/FaceLandmarks.kt
new file mode 100644
index 0000000..0fc124f
--- /dev/null
+++ b/capture/src/main/java/app/gov/uidai/face/embedding/FaceLandmarks.kt
@@ -0,0 +1,37 @@
+package app.gov.uidai.face.embedding
+
+import com.google.gson.Gson
+import com.google.gson.JsonParseException
+
+/** The capture AAR's keyJson. Same shape as Mitra's LandMark (models/facelandmark). */
+data class FaceLandmarks(
+    val leftEye: LeftEye?,
+    val mouthBottom: MouthBottom?,
+    val mouthLeft: MouthLeft?,
+    val mouthRight: MouthRight?,
+    val noseBase: NoseBase?,
+    val rightEye: RightEye?
+) {
+    data class LeftEye(val leftEyeX: Double, val leftEyeY: Double)
+    data class MouthBottom(val mouthBottomX: Double, val mouthBottomY: Double)
+    data class MouthLeft(val mouthLeftX: Double, val mouthLeftY: Double)
+    data class MouthRight(val mouthRightX: Double, val mouthRightY: Double)
+    data class NoseBase(val noseBaseX: Double, val noseBaseY: Double)
+    data class RightEye(val rightEyeX: Double, val rightEyeY: Double)
+
+    companion object {
+        /** = Mitra extractLandmarkFromString: null unless all six parts are present. */
+        fun parse(json: String): FaceLandmarks? {
+            val landmarks = try {
+                Gson().fromJson(json, FaceLandmarks::class.java)
+            } catch (e: JsonParseException) {
+                null
+            } ?: return null
+            val parts = listOf(
+                landmarks.leftEye, landmarks.rightEye, landmarks.noseBase,
+                landmarks.mouthLeft, landmarks.mouthRight, landmarks.mouthBottom
+            )
+            return landmarks.takeIf { parts.none { it == null } }
+        }
+    }
+}
```

#### `capture/src/main/java/app/gov/uidai/face/embedding/FaceAligner.kt`

```diff
diff --git a/capture/src/main/java/app/gov/uidai/face/embedding/FaceAligner.kt b/capture/src/main/java/app/gov/uidai/face/embedding/FaceAligner.kt
new file mode 100644
index 0000000..dd31751
--- /dev/null
+++ b/capture/src/main/java/app/gov/uidai/face/embedding/FaceAligner.kt
@@ -0,0 +1,78 @@
+package app.gov.uidai.face.embedding
+
+import android.graphics.Bitmap
+import app.gov.uidai.face.model.FaceAuthException
+import org.opencv.calib3d.Calib3d
+import org.opencv.core.CvType
+import org.opencv.core.Mat
+import org.opencv.core.Size
+import org.opencv.imgproc.Imgproc
+import javax.inject.Inject
+import javax.inject.Singleton
+import org.opencv.android.Utils as CvUtils
+
+/**
+ * Port of Mitra registration/utils/Utils.kt getFaceCroppedImg + getMatrix: ArcFace 112x112
+ * 5-point template scaled to 300x300, estimateAffinePartial2D, warpAffine -> 300x300 ARGB_8888.
+ */
+@Singleton
+class FaceAligner @Inject constructor(private val openCv: OpenCvLoader) {
+
+    fun align(image: Bitmap, landmarks: FaceLandmarks): Bitmap {
+        openCv.ensureLoaded()
+        val leftEye = landmarks.leftEye ?: throw FaceAuthException.LandmarksMissing()
+        val rightEye = landmarks.rightEye ?: throw FaceAuthException.LandmarksMissing()
+        val nose = landmarks.noseBase ?: throw FaceAuthException.LandmarksMissing()
+        val mouthLeft = landmarks.mouthLeft ?: throw FaceAuthException.LandmarksMissing()
+        val mouthRight = landmarks.mouthRight ?: throw FaceAuthException.LandmarksMissing()
+
+        val destMat = getMatrix(
+            38.2946 * 300 / 112, 51.6963 * 300 / 112,
+            73.5318 * 300 / 112, 51.5014 * 300 / 112,
+            56.0252 * 300 / 112, 71.7366 * 300 / 112,
+            41.5493 * 300 / 112, 92.3655 * 300 / 112,
+            70.7299 * 300 / 112, 92.2041 * 300 / 112
+        )
+        val srcMat = getMatrix(
+            leftEye.leftEyeX, leftEye.leftEyeY,
+            rightEye.rightEyeX, rightEye.rightEyeY,
+            nose.noseBaseX, nose.noseBaseY,
+            mouthLeft.mouthLeftX, mouthLeft.mouthLeftY,
+            mouthRight.mouthRightX, mouthRight.mouthRightY
+        )
+        val affine = Calib3d.estimateAffinePartial2D(srcMat, destMat)
+        // Mitra passes an empty transform straight to warpAffine; fail fast instead.
+        if (affine.empty()) {
+            release(srcMat, destMat, affine)
+            throw FaceAuthException.AlignmentFailed()
+        }
+        val imgMat = Mat(image.height, image.width, CvType.CV_32FC3)
+        CvUtils.bitmapToMat(image, imgMat)
+        val warped = Mat(300, 300, CvType.CV_32FC3)
+        Imgproc.warpAffine(imgMat, warped, affine, Size(300.0, 300.0))
+        val bitmap = Bitmap.createBitmap(warped.cols(), warped.rows(), Bitmap.Config.ARGB_8888)
+        CvUtils.matToBitmap(warped, bitmap)
+        release(srcMat, destMat, affine, imgMat, warped)
+        return bitmap
+    }
+
+    private fun getMatrix(
+        v: Double, v2: Double, v3: Double,
+        v4: Double, v5: Double, v6: Double,
+        v7: Double, v8: Double, v9: Double,
+        v10: Double
+    ): Mat {
+        val srcArray = arrayOf(
+            doubleArrayOf(v, v2), doubleArrayOf(v3, v4),
+            doubleArrayOf(v5, v6), doubleArrayOf(v7, v8),
+            doubleArrayOf(v9, v10)
+        )
+        val srcMat = Mat(5, 2, CvType.CV_32FC1)
+        for (row in 0..4) {
+            for (col in 0..1) srcMat.put(row, col, srcArray[row][col])
+        }
+        return srcMat
+    }
+
+    private fun release(vararg mats: Mat) = mats.forEach { it.release() }
+}
```

#### `capture/src/main/java/app/gov/uidai/face/embedding/FaceEmbedder.kt`

```diff
diff --git a/capture/src/main/java/app/gov/uidai/face/embedding/FaceEmbedder.kt b/capture/src/main/java/app/gov/uidai/face/embedding/FaceEmbedder.kt
new file mode 100644
index 0000000..771e410
--- /dev/null
+++ b/capture/src/main/java/app/gov/uidai/face/embedding/FaceEmbedder.kt
@@ -0,0 +1,184 @@
+package app.gov.uidai.face.embedding
+
+import android.content.Context
+import android.graphics.Bitmap
+import android.graphics.Canvas
+import android.graphics.Rect
+import app.gov.uidai.face.capture.ModelKeyStore
+import app.gov.uidai.face.model.FaceAuthException
+import dagger.hilt.android.qualifiers.ApplicationContext
+import kotlinx.coroutines.Dispatchers
+import kotlinx.coroutines.sync.Mutex
+import kotlinx.coroutines.sync.withLock
+import kotlinx.coroutines.withContext
+import org.opencv.core.Core
+import org.opencv.core.Mat
+import org.tensorflow.lite.Interpreter
+import java.io.IOException
+import java.nio.ByteBuffer
+import java.nio.ByteOrder
+import java.nio.FloatBuffer
+import java.security.GeneralSecurityException
+import javax.crypto.Cipher
+import javax.crypto.spec.GCMParameterSpec
+import javax.crypto.spec.SecretKeySpec
+import javax.inject.Inject
+import javax.inject.Singleton
+import kotlin.math.sqrt
+import org.opencv.android.Utils as CvUtils
+
+/**
+ * Port of Mitra embedding/core FaceNetLite + Embedding.getEmbeddingForFaceCroppedImage.
+ * Unlike Mitra (report F3), the model is loaded by a suspend [init] the caller awaits, and a
+ * missing model / OpenCV or a NaN / all-zero output is a typed error, never a silent result.
+ */
+@Singleton
+class FaceEmbedder @Inject constructor(
+    @ApplicationContext private val context: Context,
+    private val modelKeyStore: ModelKeyStore,
+    private val openCv: OpenCvLoader
+) {
+    // Guards init and inference: Interpreter and inputBuffer are not thread-safe.
+    private val mutex = Mutex()
+    private var interpreter: Interpreter? = null
+    private var inputBuffer: FloatBuffer? = null
+
+    /** Loads OpenCV and decrypts + loads the model once. Throws [FaceAuthException]. */
+    suspend fun init() = mutex.withLock {
+        if (interpreter != null) return@withLock
+        withContext(Dispatchers.Default) {
+            openCv.ensureLoaded()
+            val options = Interpreter.Options().apply {
+                setNumThreads(4)
+                setAllowBufferHandleOutput(true)
+                @Suppress("DEPRECATION")
+                setAllowFp16PrecisionForFp32(true)
+            }
+            val model = loadModel()
+            inputBuffer = ByteBuffer.allocateDirect(INPUT * INPUT * 4 * 3).order(ByteOrder.nativeOrder())
+                .asFloatBuffer()
+            interpreter = try {
+                Interpreter(model, options)
+            } catch (e: IllegalArgumentException) {
+                throw FaceAuthException.ModelLoadFailed(e)
+            }
+        }
+    }
+
+    /** 300x300 aligned face -> L2-normalised 512 floats (original + flipped, averaged). */
+    suspend fun embed(alignedFace: Bitmap): FloatArray = mutex.withLock {
+        val interp = interpreter ?: throw FaceAuthException.ModelNotLoaded()
+        val buffer = inputBuffer ?: throw FaceAuthException.ModelNotLoaded()
+        if (!openCv.isLoaded) throw FaceAuthException.OpenCvNotLoaded()
+        withContext(Dispatchers.Default) {
+            val image = resize(alignedFace, INPUT, INPUT)
+            val flipped = flipHorizontal(image)
+            val arr0 = run(interp, buffer, image)
+            val arr1 = run(interp, buffer, flipped)
+            if (image !== alignedFace) image.recycle()
+            flipped.recycle()
+
+            val avg = FloatArray(SIZE) { (arr0[it] + arr1[it]) / 2 }
+            var norm = 0.0
+            for (x in avg) norm += (x * x).toDouble()
+            norm = sqrt(norm)
+            if (norm == 0.0 || norm.isNaN()) throw FaceAuthException.InvalidEmbedding("zero or NaN norm")
+            for (i in avg.indices) avg[i] = (avg[i] / norm).toFloat()
+            if (avg.any { it.isNaN() }) throw FaceAuthException.InvalidEmbedding("NaN after normalisation")
+            avg
+        }
+    }
+
+    /** = FaceNetLite.getEmbeddings, plus output checks. */
+    private fun run(interp: Interpreter, buffer: FloatBuffer, processBM: Bitmap): FloatArray {
+        val bitmap = Bitmap.createBitmap(INPUT, INPUT, Bitmap.Config.ARGB_8888)
+        Canvas(bitmap).drawBitmap(processBM, null, Rect(0, 0, INPUT, INPUT), null)
+        val intValues = IntArray(INPUT * INPUT)
+        val values = FloatArray(INPUT * INPUT * 3)
+        bitmap.getPixels(intValues, 0, INPUT, 0, 0, INPUT, INPUT)
+        bitmap.recycle()
+        for (i in intValues.indices) {
+            val p = intValues[i]
+            values[i * 3 + 2] = (p and 0xFF).toFloat()
+            values[i * 3 + 1] = (p shr 8 and 0xFF).toFloat()
+            values[i * 3] = (p shr 16 and 0xFF).toFloat()
+        }
+        buffer.rewind()
+        for (v in values) buffer.put((v / 255.0f - 0.5f) / 0.5f)
+        buffer.flip()
+        val embedding = Array(1) { FloatArray(SIZE) }
+        interp.run(buffer, embedding)
+        val out = embedding[0]
+        if (out.any { it.isNaN() }) throw FaceAuthException.InvalidEmbedding("model output contains NaN")
+        if (out.all { it == 0f }) throw FaceAuthException.InvalidEmbedding("model output is all zeros")
+        return out
+    }
+
+    /** = Embedding.flipHorizontal (OpenCV Core.flip around the y axis). */
+    private fun flipHorizontal(faceCroppedBitmap: Bitmap): Bitmap {
+        val srcMat = Mat()
+        val srcBmp32 = faceCroppedBitmap.copy(Bitmap.Config.ARGB_8888, true)
+        CvUtils.bitmapToMat(srcBmp32, srcMat)
+        val destMat = Mat()
+        Core.flip(srcMat, destMat, 1)
+        val destBmp32 = Bitmap.createBitmap(INPUT, INPUT, Bitmap.Config.ARGB_8888)
+        CvUtils.matToBitmap(destMat, destBmp32)
+        srcBmp32.recycle()
+        srcMat.release()
+        destMat.release()
+        return destBmp32
+    }
+
+    /** = Embedding.resize (aspect-preserving createScaledBitmap). */
+    private fun resize(image: Bitmap, maxWidth: Int, maxHeight: Int): Bitmap {
+        val ratioBitmap = image.width.toFloat() / image.height.toFloat()
+        val ratioMax = maxWidth.toFloat() / maxHeight.toFloat()
+        var finalWidth = maxWidth
+        var finalHeight = maxHeight
+        if (ratioMax > ratioBitmap) {
+            finalWidth = (maxHeight.toFloat() * ratioBitmap).toInt()
+        } else {
+            finalHeight = (maxWidth.toFloat() / ratioBitmap).toInt()
+        }
+        return Bitmap.createScaledBitmap(image, finalWidth, finalHeight, true)
+    }
+
+    /** = CryptoUtils.loadModelFile: AES/GCM/NoPadding, 128-bit tag, IV from ModelKeyStore. */
+    private fun loadModel(): ByteBuffer {
+        val (key, iv) = modelKeyStore.read() ?: throw FaceAuthException.ModelKeysMissing()
+        try {
+            val encrypted = try {
+                context.assets.open(MODEL_FILE).use { it.readBytes() }
+            } catch (e: IOException) {
+                throw FaceAuthException.ModelLoadFailed(e)
+            }
+            val plain = try {
+                Cipher.getInstance("AES/GCM/NoPadding").run {
+                    init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
+                    doFinal(encrypted)
+                }
+            } catch (e: GeneralSecurityException) {
+                throw FaceAuthException.ModelDecryptFailed(e)
+            } catch (e: OutOfMemoryError) {
+                throw FaceAuthException.ModelDecryptFailed(e)
+            }
+            try {
+                return ByteBuffer.allocateDirect(plain.size).order(ByteOrder.nativeOrder()).apply {
+                    put(plain)
+                    rewind()
+                }
+            } finally {
+                plain.fill(0)
+            }
+        } finally {
+            key.fill(0)
+            iv.fill(0)
+        }
+    }
+
+    private companion object {
+        const val MODEL_FILE = "embedding_model_v002.txt"
+        const val INPUT = 112
+        const val SIZE = 512
+    }
+}
```

#### `capture/src/main/java/app/gov/uidai/face/model/FaceAuthError.kt`

```diff
diff --git a/capture/src/main/java/app/gov/uidai/face/model/FaceAuthError.kt b/capture/src/main/java/app/gov/uidai/face/model/FaceAuthError.kt
new file mode 100644
index 0000000..cbea687
--- /dev/null
+++ b/capture/src/main/java/app/gov/uidai/face/model/FaceAuthError.kt
@@ -0,0 +1,23 @@
+package app.gov.uidai.face.model
+
+/**
+ * Typed failures before TOKENUPGRADE is sent. Messages never carry the image, landmarks,
+ * embedding, PID, UID, tokens or keys; [code] is safe to log.
+ */
+sealed class FaceAuthException(val code: String, message: String, cause: Throwable? = null) :
+    Exception(message, cause) {
+
+    class LivenessFailed : FaceAuthException("liveness_failed", "Liveness check failed")
+    class ImageDecodeFailed : FaceAuthException("image_decode_failed", "Captured image could not be decoded")
+    class LandmarksMissing : FaceAuthException("landmark_missing", "Landmark JSON missing or incomplete")
+    class OpenCvNotLoaded : FaceAuthException("opencv_not_loaded", "OpenCV native library failed to load")
+    class AlignmentFailed : FaceAuthException("alignment_failed", "Affine estimation returned no transform")
+    class ModelKeysMissing : FaceAuthException("model_keys_missing", "Embedding model key/IV not stored; run DEVICEREGISTRATION")
+    class ModelDecryptFailed(cause: Throwable) :
+        FaceAuthException("model_decrypt_failed", "Embedding model decryption failed", cause)
+    class ModelLoadFailed(cause: Throwable) :
+        FaceAuthException("model_load_failed", "Embedding model asset unreadable or rejected by TFLite", cause)
+    class ModelNotLoaded : FaceAuthException("model_not_loaded", "Embedding model not loaded; await FaceEmbedder.init()")
+    class InvalidEmbedding(reason: String) : FaceAuthException("invalid_embedding", "Embedding invalid: $reason")
+    class PidBuildFailed(cause: Throwable) : FaceAuthException("pid_build_failed", "PID encryption failed", cause)
+}
```

#### `capture/src/main/java/app/gov/uidai/face/model/FaceAuthResult.kt`

```diff
diff --git a/capture/src/main/java/app/gov/uidai/face/model/FaceAuthResult.kt b/capture/src/main/java/app/gov/uidai/face/model/FaceAuthResult.kt
new file mode 100644
index 0000000..c7201fe
--- /dev/null
+++ b/capture/src/main/java/app/gov/uidai/face/model/FaceAuthResult.kt
@@ -0,0 +1,4 @@
+package app.gov.uidai.face.model
+
+/** TOKENUPGRADE result. The L1 tokens stay in FaceSecureStore. */
+data class FaceAuthResult(val tokenType: String)
```

#### `capture/src/main/java/app/gov/uidai/face/pid/PidModels.kt`

```diff
diff --git a/capture/src/main/java/app/gov/uidai/face/pid/PidModels.kt b/capture/src/main/java/app/gov/uidai/face/pid/PidModels.kt
new file mode 100644
index 0000000..e3a02a8
--- /dev/null
+++ b/capture/src/main/java/app/gov/uidai/face/pid/PidModels.kt
@@ -0,0 +1,76 @@
+package app.gov.uidai.face.pid
+
+import com.google.gson.annotations.SerializedName
+
+// Gson mirrors of Mitra models/createpid. Field ORDER and names are the wire format (Gson emits
+// declaration order and drops nulls), so keep them exactly as in Mitra's Java classes.
+
+/** = CaptureRdRequest.java (constructor-set flags hardcoded as in Mitra). */
+class CaptureRdRequest(
+    @SerializedName("header") val header: PidHeader,
+    @SerializedName("pidOptions") val pidOptions: PidOptions,
+    @SerializedName("sKey") val sKey: Skey,
+    @SerializedName("hmac") val hmac: String,
+    @SerializedName("data") val data: Data,
+    @SerializedName("isOAEPEnabled") val isOAEPEnabled: Boolean = true,
+    @SerializedName("captureMetaInfo") val captureMetaInfo: String = "auditData",
+    val checkForLiveness: Boolean = false,
+    val computeEmbedding: Boolean = false,
+    val audit: Boolean = false,
+    val livenessCheckPassed: Boolean = true
+)
+
+/** = HeaderInfo.java */
+class PidHeader(
+    @SerializedName("appId") val appId: String,
+    @SerializedName("appVer") val appVer: String,
+    @SerializedName("deviceId") val deviceId: String,
+    @SerializedName("deviceOs") val deviceOs: String,
+    @SerializedName("deviceOsVer") val deviceOsVer: String
+)
+
+/** = PidOptions.java as parsed from generateFaceRDRequest()'s XML (CaptureRequest adds no fields). */
+class PidOptions(
+    val ver: String,
+    val env: String,
+    val opts: Opts,
+    val demo: String? = null,
+    val custOpts: CustOpts,
+    val bioData: Any? = null
+)
+
+/** = Opts.java. Empty XML int attributes parse to 0 (verified with Mitra's Jackson 2.15.2). */
+class Opts(
+    val fCount: Int = 0,
+    val fType: Int = 0,
+    val iCount: Int = 0,
+    val iType: Int = 0,
+    val pCount: Int,
+    val pType: Int,
+    val format: Int = 0,
+    val pidVer: String = "2.0",
+    val timeout: Int = 0,
+    val otp: String = "",
+    val wadh: String = "",
+    val posh: String = ""
+)
+
+/** = CustOpts.java */
+class CustOpts(@SerializedName("param") val nameValues: List<NameValue>)
+
+/** = NameValue.java */
+class NameValue(val name: String, val value: String)
+
+/** = Skey.java */
+class Skey(@SerializedName("ci") val ci: String, @SerializedName("value") val value: String)
+
+/** = Data.java */
+class Data(@SerializedName("type") val type: String, @SerializedName("value") val value: String)
+
+/** = FaceData.java. images / rawImage are never set in the onboarding flow, so Gson drops them. */
+class FaceData(
+    @SerializedName("timestamp") val timeStamp: String,
+    @SerializedName("images") val images: List<String>? = null,
+    @SerializedName("embedding") val embedding: String?,
+    @SerializedName("rawImage") val rawImage: String? = null
+)
```

#### `capture/src/main/java/app/gov/uidai/face/pid/PidBuilder.kt`

```diff
diff --git a/capture/src/main/java/app/gov/uidai/face/pid/PidBuilder.kt b/capture/src/main/java/app/gov/uidai/face/pid/PidBuilder.kt
new file mode 100644
index 0000000..c25bda4
--- /dev/null
+++ b/capture/src/main/java/app/gov/uidai/face/pid/PidBuilder.kt
@@ -0,0 +1,60 @@
+package app.gov.uidai.face.pid
+
+import app.gov.uidai.face.crypto.EmbeddingEncoder
+import app.gov.uidai.face.crypto.GatewayCrypto
+import app.gov.uidai.face.crypto.PidCipher
+import com.google.gson.Gson
+import java.util.UUID
+
+/**
+ * Port of Mitra FaceAuthViewModel.generateCreatePidRequest + CaptureRequestHandler (report §6).
+ * Pure JVM. ONE timestamp drives everything: FaceData.timestamp, IV (last 12 bytes), AAD (last
+ * 16), the 19-byte prefix on data, and the hmac (no prefix). Output is Base64.DEFAULT, as Mitra.
+ */
+class PidBuilder(private val cipher: PidCipher) {
+
+    // Mitra uses a default Gson(): HTML-escaping on ('=' is written as a backslash-u003d escape),
+    // nulls dropped. PidBuilderTest pins this against Mitra's real output.
+    private val gson = Gson()
+
+    fun build(
+        embedding: FloatArray,
+        header: PidHeader,
+        staging: Boolean,
+        txnId: String = UUID.randomUUID().toString(),
+        ts: String = GatewayCrypto.cryptoTimestamp()
+    ): String {
+        val faceData = FaceData(timeStamp = ts, embedding = EmbeddingEncoder.encode(embedding))
+        val sealed = cipher.seal(gson.toJson(faceData).toByteArray(Charsets.UTF_8), ts)
+        val request = CaptureRdRequest(
+            header = header,
+            pidOptions = pidOptions(staging, txnId),
+            sKey = Skey(sealed.ci, sealed.sKey),
+            hmac = sealed.hmac,
+            data = Data(RESPONSE_TYPE_JSON, sealed.data)
+        )
+        return GatewayCrypto.b64Default(gson.toJson(request).toByteArray(Charsets.UTF_8))
+    }
+
+    companion object {
+        const val RESPONSE_TYPE_JSON = "J"
+        const val DEVICE_OS = "Android"
+
+        /** = generateFaceRDRequest() XML, parsed, then opts.pType = 3, opts.pCount = 1. */
+        fun pidOptions(staging: Boolean, txnId: String) = PidOptions(
+            ver = "1.0",
+            env = if (staging) "S" else "P",
+            opts = Opts(pCount = 1, pType = 3),
+            custOpts = CustOpts(
+                listOf(
+                    NameValue("txnId", txnId),
+                    NameValue("purpose", "auth"),
+                    NameValue("language", "en"),
+                    NameValue("cameraUsage", "B"),
+                    NameValue("auaCode", "000"),
+                    NameValue("auaName", "UIDAI")
+                )
+            )
+        )
+    }
+}
```

#### `capture/src/main/java/app/gov/uidai/face/crypto/PidCipher.kt`

```diff
diff --git a/capture/src/main/java/app/gov/uidai/face/crypto/PidCipher.kt b/capture/src/main/java/app/gov/uidai/face/crypto/PidCipher.kt
index c1c9d77..05d71a9 100644
--- a/capture/src/main/java/app/gov/uidai/face/crypto/PidCipher.kt
+++ b/capture/src/main/java/app/gov/uidai/face/crypto/PidCipher.kt
@@ -1,15 +1,17 @@
 package app.gov.uidai.face.crypto
 
 import app.gov.uidai.face.config.FaceConfig
+import java.security.PublicKey
+import java.security.cert.X509Certificate
 
 /** Inner PID layer. Port of Mitra CaptureRequestHandler getData / getSkey / getHmac. */
-class PidCipher(config: FaceConfig) {
+class PidCipher internal constructor(private val publicKey: PublicKey, val ci: String) {
 
-    private val cert = GatewayCrypto.parseCert(
-        if (config.staging) GatewayCerts.PID_STAGING else GatewayCerts.PID_PROD
+    constructor(config: FaceConfig) : this(
+        GatewayCrypto.parseCert(if (config.staging) GatewayCerts.PID_STAGING else GatewayCerts.PID_PROD)
     )
 
-    val ci: String = GatewayCrypto.certificateIdentifier(cert)
+    private constructor(cert: X509Certificate) : this(cert.publicKey, GatewayCrypto.certificateIdentifier(cert))
 
     class Sealed(val data: String, val sKey: String, val ci: String, val hmac: String)
 
@@ -22,7 +24,7 @@ class PidCipher(config: FaceConfig) {
             val hmac = GatewayCrypto.gcmEncrypt(key, GatewayCrypto.sha256(faceDataJson), ts, useAad = true)
             return Sealed(
                 data = GatewayCrypto.b64(tsBytes + ct),
-                sKey = GatewayCrypto.b64(GatewayCrypto.wrapSessionKey(key, ts, cert.publicKey)),
+                sKey = GatewayCrypto.b64(GatewayCrypto.wrapSessionKey(key, ts, publicKey)),
                 ci = ci,
                 hmac = GatewayCrypto.b64(hmac)
             )
```

#### `capture/src/main/java/app/gov/uidai/face/crypto/GatewayCerts.kt`

```diff
diff --git a/capture/src/main/java/app/gov/uidai/face/crypto/GatewayCerts.kt b/capture/src/main/java/app/gov/uidai/face/crypto/GatewayCerts.kt
index e3c57b9..d4c9e2b 100644
--- a/capture/src/main/java/app/gov/uidai/face/crypto/GatewayCerts.kt
+++ b/capture/src/main/java/app/gov/uidai/face/crypto/GatewayCerts.kt
@@ -94,0 +95,2 @@ AyBSTdQNG+q94Ww/PKBDgIvnR2JzpYA+eHqu45CJDy5zA1oHT1N7JZlm5GPe798g
+    // TODO(prod): Mitra's ACTIVE prod FaceRD cert (e-Mudhra, notAfter 2025-09-23, ci 20250923).
+    //  Confirm with backend which prod cert/ci they decrypt with before any prod release.
```

#### `capture/src/main/java/app/gov/uidai/face/capture/ModelKeyStore.kt`

```diff
diff --git a/capture/src/main/java/app/gov/uidai/face/capture/ModelKeyStore.kt b/capture/src/main/java/app/gov/uidai/face/capture/ModelKeyStore.kt
index 10dfb80..18dd5b2 100644
--- a/capture/src/main/java/app/gov/uidai/face/capture/ModelKeyStore.kt
+++ b/capture/src/main/java/app/gov/uidai/face/capture/ModelKeyStore.kt
@@ -6,6 +6,7 @@ import androidx.core.content.edit
 import androidx.security.crypto.EncryptedSharedPreferences
 import androidx.security.crypto.MasterKey
 import app.gov.uidai.face.config.FaceConfig
+import app.gov.uidai.face.crypto.GatewayCrypto
 import dagger.hilt.android.qualifiers.ApplicationContext
 import javax.inject.Inject
 import javax.inject.Singleton
@@ -41,5 +42,15 @@ class ModelKeyStore @Inject constructor(
     fun hasKeys(): Boolean =
         !prefs.getString(keyAlias, null).isNullOrEmpty() && !prefs.getString(ivAlias, null).isNullOrEmpty()
 
+    /**
+     * Base64-decoded AES key and GCM IV, as CryptoUtils.keyRegeneration / loadModelFile decode
+     * them. Null if either is missing. Callers must zero both arrays after use.
+     */
+    fun read(): Pair<ByteArray, ByteArray>? {
+        val key = prefs.getString(keyAlias, null)?.takeIf { it.isNotEmpty() } ?: return null
+        val iv = prefs.getString(ivAlias, null)?.takeIf { it.isNotEmpty() } ?: return null
+        return GatewayCrypto.unb64(key) to GatewayCrypto.unb64(iv)
+    }
+
     private companion object { const val FILE = "shared_preferences_secrets" }
 }
```

#### `capture/src/main/java/app/gov/uidai/face/capture/FaceCaptureContract.kt`

```diff
diff --git a/capture/src/main/java/app/gov/uidai/face/capture/FaceCaptureContract.kt b/capture/src/main/java/app/gov/uidai/face/capture/FaceCaptureContract.kt
index 60cf366..d6bdbbe 100644
--- a/capture/src/main/java/app/gov/uidai/face/capture/FaceCaptureContract.kt
+++ b/capture/src/main/java/app/gov/uidai/face/capture/FaceCaptureContract.kt
@@ -21,7 +21,9 @@ sealed interface FaceCaptureResult {
         val landmarkJson: String,
         val cameraUsed: String?,
         val faceRatio: Float,
-        val livenessMessage: String?
+        val livenessMessage: String?,
+        /** = Mitra: livenessMessage == getString(R.string.liveness_failed). */
+        val livenessFailed: Boolean
     ) : FaceCaptureResult
     data object Back : FaceCaptureResult
     data object Backgrounded : FaceCaptureResult
@@ -70,7 +72,9 @@ class FaceCaptureContract(
                     landmarkJson = intent?.getStringExtra(KEY_JSON).orEmpty(),
                     cameraUsed = intent?.getStringExtra(CAMERA_USED),
                     faceRatio = intent?.getFloatExtra(FACE_RATIO, 0f) ?: 0f,
-                    livenessMessage = intent?.getStringExtra(KEY_LIVENESS_MESSAGE)
+                    livenessMessage = intent?.getStringExtra(KEY_LIVENESS_MESSAGE),
+                    livenessFailed = intent?.getStringExtra(KEY_LIVENESS_MESSAGE) ==
+                        appContext.getString(com.uidai.facedetection.R.string.liveness_failed)
                 )
             }
         }
```

#### `capture/src/main/java/app/gov/uidai/face/repository/FaceAuthRepository.kt`

```diff
diff --git a/capture/src/main/java/app/gov/uidai/face/repository/FaceAuthRepository.kt b/capture/src/main/java/app/gov/uidai/face/repository/FaceAuthRepository.kt
index 0a509ee..5cb9f76 100644
--- a/capture/src/main/java/app/gov/uidai/face/repository/FaceAuthRepository.kt
+++ b/capture/src/main/java/app/gov/uidai/face/repository/FaceAuthRepository.kt
@@ -1,5 +1,6 @@
 package app.gov.uidai.face.repository
 
+import app.gov.uidai.face.model.FaceAuthResult
 import app.gov.uidai.face.model.FaceRegistration
 import app.gov.uidai.face.model.OtpSession
 import app.gov.uidai.registration.data.remote.network.ApiResult
@@ -16,4 +17,10 @@ interface FaceAuthRepository {
 
     /** = Mitra DEVICEREGISTRATION. Stores session tokens + model keys. */
     suspend fun deviceRegistration(uid: String, otp: String, otpTxnId: String): ApiResult<FaceRegistration>
+
+    /**
+     * = Mitra TOKENUPGRADE (Bearer = L0 sessionToken). Stores sessionTokenL1 / refreshTokenL1 on
+     * success, clears them on error. [pidRequest] is the Base64.DEFAULT PID from PidBuilder.
+     */
+    suspend fun tokenUpgrade(uid: String, pidRequest: String): ApiResult<FaceAuthResult>
 }
```

#### `capture/src/main/java/app/gov/uidai/face/repository/impl/FaceAuthRepositoryImpl.kt`

```diff
diff --git a/capture/src/main/java/app/gov/uidai/face/repository/impl/FaceAuthRepositoryImpl.kt b/capture/src/main/java/app/gov/uidai/face/repository/impl/FaceAuthRepositoryImpl.kt
index 3542baf..70666e8 100644
--- a/capture/src/main/java/app/gov/uidai/face/repository/impl/FaceAuthRepositoryImpl.kt
+++ b/capture/src/main/java/app/gov/uidai/face/repository/impl/FaceAuthRepositoryImpl.kt
@@ -9,6 +9,7 @@ import app.gov.uidai.face.data.remote.GatewayCaller
 import app.gov.uidai.face.data.remote.PlayIntegrityProvider
 import app.gov.uidai.face.data.remote.network.DeviceIdProvider
 import app.gov.uidai.face.data.remote.network.GatewayAction
+import app.gov.uidai.face.model.FaceAuthResult
 import app.gov.uidai.face.model.FaceRegistration
 import app.gov.uidai.face.model.OtpSession
 import app.gov.uidai.face.proto.Apicommon
@@ -18,6 +19,8 @@ import app.gov.uidai.face.proto.Apisecurityservice.NonceRequestPayload
 import app.gov.uidai.face.proto.Apisecurityservice.NonceResponsePayload
 import app.gov.uidai.face.proto.Apisecurityservice.SessionTokenRequestPayload
 import app.gov.uidai.face.proto.Apisecurityservice.SessionTokenResponsePayload
+import app.gov.uidai.face.proto.Apisecurityservice.TokenUpgradeRequestPayload
+import app.gov.uidai.face.proto.Apisecurityservice.TokenUpgradeResponsePayload
 import app.gov.uidai.face.repository.FaceAuthRepository
 import app.gov.uidai.face.store.FaceSecureStore
 import app.gov.uidai.registration.data.remote.network.ApiResult
@@ -153,6 +156,42 @@ class FaceAuthRepositoryImpl @Inject constructor(
         }
     }
 
+    // No dbg() here: the payload carries the UID + PID and the response carries the L1 tokens.
+    override suspend fun tokenUpgrade(uid: String, pidRequest: String): ApiResult<FaceAuthResult> {
+        if (store.sessionToken.isNullOrEmpty()) return ApiResult.Error("No L0 sessionToken; run DEVICEREGISTRATION first")
+        val payload = TokenUpgradeRequestPayload.newBuilder()
+            .setPidRequest(pidRequest)
+            .setDeviceId(deviceIdProvider.deviceId)
+            .setUid(uid)
+            .setIsMinor(false)   // Mitra hardcodes false (report F2); vid is not set
+            .build()
+        val result = caller.encrypted(GatewayAction.TOKEN_UPGRADE, payload.toByteArray()) {
+            TokenUpgradeResponsePayload.parseFrom(it)
+        }
+        return when (result) {
+            is ApiResult.Success -> {
+                val r = result.data
+                if (r.sessionToken.isEmpty() || r.refreshToken.isEmpty()) {
+                    clearL1Tokens()
+                    ApiResult.Error("TOKENUPGRADE response without L1 tokens")
+                } else {
+                    store.sessionTokenL1 = r.sessionToken
+                    store.refreshTokenL1 = r.refreshToken
+                    ApiResult.Success(FaceAuthResult(tokenType = r.tokenType))
+                }
+            }
+            is ApiResult.Error -> {
+                clearL1Tokens()
+                result
+            }
+        }
+    }
+
+    private fun clearL1Tokens() {
+        store.sessionTokenL1 = null
+        store.refreshTokenL1 = null
+    }
+
     private suspend fun integrityToken(nonce: String): String =
         integrityToken ?: try {
             integrity.token(nonce)
```

#### `capture/src/main/java/app/gov/uidai/face/usecase/FaceAuthUseCase.kt`

```diff
diff --git a/capture/src/main/java/app/gov/uidai/face/usecase/FaceAuthUseCase.kt b/capture/src/main/java/app/gov/uidai/face/usecase/FaceAuthUseCase.kt
new file mode 100644
index 0000000..4fa8e2d
--- /dev/null
+++ b/capture/src/main/java/app/gov/uidai/face/usecase/FaceAuthUseCase.kt
@@ -0,0 +1,14 @@
+package app.gov.uidai.face.usecase
+
+import app.gov.uidai.face.capture.FaceCaptureResult
+import app.gov.uidai.face.model.FaceAuthResult
+import app.gov.uidai.registration.data.remote.network.ApiResult
+
+interface FaceAuthUseCase {
+
+    /**
+     * Capture result -> align -> embed -> PID -> TOKENUPGRADE. Pre-network failures come back as
+     * ApiResult.Error with a FaceAuthException in errorData; gateway failures carry GatewayError.
+     */
+    suspend fun authenticate(uid: String, capture: FaceCaptureResult.Captured): ApiResult<FaceAuthResult>
+}
```

#### `capture/src/main/java/app/gov/uidai/face/usecase/impl/FaceAuthUseCaseImpl.kt`

```diff
diff --git a/capture/src/main/java/app/gov/uidai/face/usecase/impl/FaceAuthUseCaseImpl.kt b/capture/src/main/java/app/gov/uidai/face/usecase/impl/FaceAuthUseCaseImpl.kt
new file mode 100644
index 0000000..899523e
--- /dev/null
+++ b/capture/src/main/java/app/gov/uidai/face/usecase/impl/FaceAuthUseCaseImpl.kt
@@ -0,0 +1,103 @@
+package app.gov.uidai.face.usecase.impl
+
+import android.graphics.Bitmap
+import android.graphics.BitmapFactory
+import android.os.Build
+import android.util.Base64
+import app.gov.uidai.face.capture.FaceCaptureResult
+import app.gov.uidai.face.config.FaceConfig
+import app.gov.uidai.face.crypto.PidCipher
+import app.gov.uidai.face.data.remote.network.DeviceIdProvider
+import app.gov.uidai.face.embedding.FaceAligner
+import app.gov.uidai.face.embedding.FaceEmbedder
+import app.gov.uidai.face.embedding.FaceLandmarks
+import app.gov.uidai.face.model.FaceAuthException
+import app.gov.uidai.face.model.FaceAuthResult
+import app.gov.uidai.face.pid.PidBuilder
+import app.gov.uidai.face.pid.PidHeader
+import app.gov.uidai.face.repository.FaceAuthRepository
+import app.gov.uidai.face.usecase.FaceAuthUseCase
+import app.gov.uidai.registration.data.remote.network.ApiResult
+import kotlinx.coroutines.CancellationException
+import kotlinx.coroutines.Dispatchers
+import kotlinx.coroutines.withContext
+import javax.inject.Inject
+
+class FaceAuthUseCaseImpl @Inject constructor(
+    private val aligner: FaceAligner,
+    private val embedder: FaceEmbedder,
+    pidCipher: PidCipher,
+    private val config: FaceConfig,
+    private val deviceIdProvider: DeviceIdProvider,
+    private val repository: FaceAuthRepository
+) : FaceAuthUseCase {
+
+    private val pidBuilder = PidBuilder(pidCipher)
+
+    override suspend fun authenticate(
+        uid: String,
+        capture: FaceCaptureResult.Captured
+    ): ApiResult<FaceAuthResult> {
+        if (!UID_REGEX.matches(uid)) return ApiResult.Error("UID must be 12 digits")
+        val pid = try {
+            buildPid(capture)
+        } catch (e: CancellationException) {
+            throw e
+        } catch (e: FaceAuthException) {
+            return ApiResult.Error(e.message.orEmpty(), errorData = e)
+        } catch (e: Exception) {
+            // Class name only: messages from lower layers are not vetted for sensitive data.
+            return ApiResult.Error("Face auth failed: ${e.javaClass.simpleName}")
+        }
+        return repository.tokenUpgrade(uid, pid)
+    }
+
+    private suspend fun buildPid(capture: FaceCaptureResult.Captured): String {
+        if (capture.livenessFailed) throw FaceAuthException.LivenessFailed()
+        embedder.init()
+        return withContext(Dispatchers.Default) {
+            val landmarks = FaceLandmarks.parse(capture.landmarkJson) ?: throw FaceAuthException.LandmarksMissing()
+            val image = decodeImage(capture.imageBase64)
+            val aligned = try {
+                aligner.align(image, landmarks)
+            } finally {
+                image.recycle()
+            }
+            val embedding = try {
+                embedder.embed(aligned)
+            } finally {
+                aligned.recycle()
+            }
+            try {
+                pidBuilder.build(embedding, header(), config.staging)
+            } catch (e: Exception) {
+                throw FaceAuthException.PidBuildFailed(e)
+            } finally {
+                embedding.fill(0f)
+            }
+        }
+    }
+
+    /** = Mitra processFaceImage: Base64.DEFAULT decode, then BitmapFactory. */
+    private fun decodeImage(imageBase64: String): Bitmap {
+        val bytes = try {
+            Base64.decode(imageBase64, Base64.DEFAULT)
+        } catch (e: IllegalArgumentException) {
+            throw FaceAuthException.ImageDecodeFailed()
+        }
+        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: throw FaceAuthException.ImageDecodeFailed()
+    }
+
+    /** = Mitra HeaderInfo: appId per flavor, appVer "1.3.2" (report F5), padded ANDROID_ID, SDK_INT. */
+    private fun header() = PidHeader(
+        appId = config.pidAppId,
+        appVer = FaceConfig.PID_APP_VER,
+        deviceId = deviceIdProvider.deviceId,
+        deviceOs = PidBuilder.DEVICE_OS,
+        deviceOsVer = "${Build.VERSION.SDK_INT}"
+    )
+
+    private companion object {
+        val UID_REGEX = Regex("\\d{12}")
+    }
+}
```

#### `capture/src/main/java/app/gov/uidai/face/di/FaceBindingModule.kt`

```diff
diff --git a/capture/src/main/java/app/gov/uidai/face/di/FaceBindingModule.kt b/capture/src/main/java/app/gov/uidai/face/di/FaceBindingModule.kt
index b0f4f35..802cc59 100644
--- a/capture/src/main/java/app/gov/uidai/face/di/FaceBindingModule.kt
+++ b/capture/src/main/java/app/gov/uidai/face/di/FaceBindingModule.kt
@@ -2,7 +2,9 @@ package app.gov.uidai.face.di
 
 import app.gov.uidai.face.repository.FaceAuthRepository
 import app.gov.uidai.face.repository.impl.FaceAuthRepositoryImpl
+import app.gov.uidai.face.usecase.FaceAuthUseCase
 import app.gov.uidai.face.usecase.FaceRegistrationUseCase
+import app.gov.uidai.face.usecase.impl.FaceAuthUseCaseImpl
 import app.gov.uidai.face.usecase.impl.FaceRegistrationUseCaseImpl
 import dagger.Binds
 import dagger.Module
@@ -26,4 +28,10 @@ abstract class FaceBindingModule {
     abstract fun bindFaceRegistrationUseCase(
         impl: FaceRegistrationUseCaseImpl
     ): FaceRegistrationUseCase
+
+    @Binds
+    @Singleton
+    abstract fun bindFaceAuthUseCase(
+        impl: FaceAuthUseCaseImpl
+    ): FaceAuthUseCase
 }
```

#### `capture/src/main/java/app/gov/uidai/face/di/FaceGatewayModule.kt`

```diff
diff --git a/capture/src/main/java/app/gov/uidai/face/di/FaceGatewayModule.kt b/capture/src/main/java/app/gov/uidai/face/di/FaceGatewayModule.kt
index c6bceda..457d12d 100644
--- a/capture/src/main/java/app/gov/uidai/face/di/FaceGatewayModule.kt
+++ b/capture/src/main/java/app/gov/uidai/face/di/FaceGatewayModule.kt
@@ -64,12 +64,21 @@ object FaceGatewayModule {
             .callTimeout(90, TimeUnit.SECONDS)
             .addInterceptor(GatewayHeaderInterceptor(deviceIdProvider, store))
             .apply {
-                // After GatewayHeaderInterceptor so the X-* / Authorization headers are visible.
+                // After GatewayHeaderInterceptor so the X-* headers are visible. Authorization is
+                // redacted: it carries the SUT / L0 session token (TOKENUPGRADE) in plaintext.
                 if (BuildConfig.DEBUG) {
-                    addInterceptor(ChuckerInterceptor.Builder(context).collector(ChuckerCollector(context)).build())
+                    addInterceptor(
+                        ChuckerInterceptor.Builder(context)
+                            .collector(ChuckerCollector(context))
+                            .redactHeaders("Authorization")
+                            .build()
+                    )
                     addInterceptor(
                         HttpLoggingInterceptor { Log.d("FaceGwHttp", it) }
-                            .apply { level = HttpLoggingInterceptor.Level.BODY }
+                            .apply {
+                                level = HttpLoggingInterceptor.Level.BODY
+                                redactHeader("Authorization")
+                            }
                     )
                 }
             }
```

#### `capture/src/main/java/app/gov/uidai/registration/ui/dashboard/DashboardViewModel.kt`

```diff
diff --git a/capture/src/main/java/app/gov/uidai/registration/ui/dashboard/DashboardViewModel.kt b/capture/src/main/java/app/gov/uidai/registration/ui/dashboard/DashboardViewModel.kt
index fb4685e..b4b27f8 100644
--- a/capture/src/main/java/app/gov/uidai/registration/ui/dashboard/DashboardViewModel.kt
+++ b/capture/src/main/java/app/gov/uidai/registration/ui/dashboard/DashboardViewModel.kt
@@ -1,10 +1,15 @@
 package app.gov.uidai.registration.ui.dashboard
 
+import android.util.Log
 import androidx.lifecycle.ViewModel
 import androidx.lifecycle.viewModelScope
 import app.gov.uidai.capture.BuildConfig
+import app.gov.uidai.face.capture.FaceCaptureResult
 import app.gov.uidai.face.capture.ModelKeyStore
 import app.gov.uidai.face.config.FaceConfig
+import app.gov.uidai.face.data.remote.network.GatewayError
+import app.gov.uidai.face.model.FaceAuthException
+import app.gov.uidai.face.usecase.FaceAuthUseCase
 import app.gov.uidai.registration.data.remote.network.ApiResult
 import app.gov.uidai.registration.model.DashboardTab
 import app.gov.uidai.registration.model.DashboardUiState
@@ -21,7 +26,8 @@ import javax.inject.Inject
 class DashboardViewModel @Inject constructor(
     private val dashboardUseCase: DashboardUseCase,
     val faceConfig: FaceConfig,
-    private val modelKeyStore: ModelKeyStore
+    private val modelKeyStore: ModelKeyStore,
+    private val faceAuthUseCase: FaceAuthUseCase
 ) : ViewModel() {
 
     private val _uiState = MutableStateFlow(DashboardUiState())
@@ -164,6 +170,33 @@ class DashboardViewModel @Inject constructor(
         val iv = BuildConfig.FACE_MODEL_IV
         if (key.isNotBlank() && iv.isNotBlank()) modelKeyStore.save(key, iv)
     }
+
+    /**
+     * Debug harness: TOKENUPGRADE with FACE_TEST_UID (empty in release, so this is a no-op there).
+     * Logs ONLY status, error code and requestId: never the image, embedding, PID, UID or tokens.
+     */
+    fun authenticateFace(capture: FaceCaptureResult.Captured) {
+        val uid = BuildConfig.FACE_TEST_UID
+        if (uid.isBlank()) {
+            Log.d(FACE_AUTH_TAG, "status=SKIPPED code=no_test_uid")
+            return
+        }
+        viewModelScope.launch {
+            val line = when (val result = faceAuthUseCase.authenticate(uid, capture)) {
+                is ApiResult.Success -> "status=SUCCESS"
+                is ApiResult.Error -> when (val data = result.errorData) {
+                    is FaceAuthException -> "status=ERROR code=${data.code}"
+                    is GatewayError -> "status=ERROR http=${result.code} code=${data.code} requestId=${data.requestId}"
+                    else -> "status=ERROR http=${result.code}"
+                }
+            }
+            Log.d(FACE_AUTH_TAG, line)
+        }
+    }
+
+    private companion object {
+        const val FACE_AUTH_TAG = "FaceAuth"
+    }
 }
 
 sealed class OverrideResult {
```

#### `capture/src/main/java/app/gov/uidai/registration/ui/dashboard/DashboardRoute.kt`

```diff
diff --git a/capture/src/main/java/app/gov/uidai/registration/ui/dashboard/DashboardRoute.kt b/capture/src/main/java/app/gov/uidai/registration/ui/dashboard/DashboardRoute.kt
index bd190b6..93bcabe 100644
--- a/capture/src/main/java/app/gov/uidai/registration/ui/dashboard/DashboardRoute.kt
+++ b/capture/src/main/java/app/gov/uidai/registration/ui/dashboard/DashboardRoute.kt
@@ -95,6 +95,7 @@ fun DashboardRoute(
         }
         Log.d("FaceCap", summary)
         Toast.makeText(context, "Face capture: ${result.javaClass.simpleName}", Toast.LENGTH_SHORT).show()
+        if (result is FaceCaptureResult.Captured) viewModel.authenticateFace(result)
     }
     val launchFaceCapture = {
         viewModel.prepareFaceCapture()
```

#### `capture/src/test/java/app/gov/uidai/face/crypto/EmbeddingEncoderTest.kt`

```diff
diff --git a/capture/src/test/java/app/gov/uidai/face/crypto/EmbeddingEncoderTest.kt b/capture/src/test/java/app/gov/uidai/face/crypto/EmbeddingEncoderTest.kt
new file mode 100644
index 0000000..90bf259
--- /dev/null
+++ b/capture/src/test/java/app/gov/uidai/face/crypto/EmbeddingEncoderTest.kt
@@ -0,0 +1,35 @@
+package app.gov.uidai.face.crypto
+
+import org.junit.Assert.assertEquals
+import org.junit.Assert.assertFalse
+import org.junit.Test
+import java.nio.ByteBuffer
+import java.nio.ByteOrder
+
+class EmbeddingEncoderTest {
+
+    private val embedding = FloatArray(512) { (it - 256) / 512f }
+
+    @Test fun blobIs2112BytesWithHeader() {
+        val blob = GatewayCrypto.unb64(EmbeddingEncoder.encode(embedding))
+        assertEquals(2112, blob.size)
+        val header = String(blob.copyOfRange(0, 64), Charsets.US_ASCII)
+        assertEquals(EmbeddingEncoder.HEADER, header)
+        assertEquals("FIE0001000101000000002048" + "0".repeat(39), header)
+    }
+
+    @Test fun floatsAreLittleEndianAfterHeader() {
+        val blob = GatewayCrypto.unb64(EmbeddingEncoder.encode(embedding))
+        val floats = ByteBuffer.wrap(blob, 64, 2048).order(ByteOrder.LITTLE_ENDIAN)
+        for (expected in embedding) assertEquals(expected, floats.float, 0f)
+    }
+
+    @Test fun encodingIsNoWrap() {
+        assertFalse(EmbeddingEncoder.encode(embedding).contains('\n'))
+    }
+
+    @Test(expected = IllegalArgumentException::class)
+    fun rejectsWrongLength() {
+        EmbeddingEncoder.encode(FloatArray(511))
+    }
+}
```

#### `capture/src/test/java/app/gov/uidai/face/pid/PidBuilderTest.kt`

```diff
diff --git a/capture/src/test/java/app/gov/uidai/face/pid/PidBuilderTest.kt b/capture/src/test/java/app/gov/uidai/face/pid/PidBuilderTest.kt
new file mode 100644
index 0000000..422d634
--- /dev/null
+++ b/capture/src/test/java/app/gov/uidai/face/pid/PidBuilderTest.kt
@@ -0,0 +1,222 @@
+package app.gov.uidai.face.pid
+
+import app.gov.uidai.face.crypto.EmbeddingEncoder
+import app.gov.uidai.face.crypto.GatewayCrypto
+import app.gov.uidai.face.crypto.PidCipher
+import app.gov.uidai.face.embedding.FaceLandmarks
+import com.google.gson.Gson
+import com.google.gson.JsonObject
+import com.google.gson.JsonParser
+import org.junit.Assert.assertArrayEquals
+import org.junit.Assert.assertEquals
+import org.junit.Assert.assertFalse
+import org.junit.Assert.assertNotNull
+import org.junit.Assert.assertNull
+import org.junit.Assert.assertTrue
+import org.junit.Test
+import java.security.KeyPair
+import java.security.KeyPairGenerator
+import java.security.spec.MGF1ParameterSpec
+import javax.crypto.AEADBadTagException
+import javax.crypto.Cipher
+import javax.crypto.spec.GCMParameterSpec
+import javax.crypto.spec.OAEPParameterSpec
+import javax.crypto.spec.PSource
+import javax.crypto.spec.SecretKeySpec
+
+class PidBuilderTest {
+
+    private val ts = "2026-12-18T10:20:30"   // 19 bytes, Mitra formatToISO8601DateFormat shape
+    private val txnId = "11111111-2222-3333-4444-555555555555"
+    private val ci = "20991231"
+    private val embedding = FloatArray(512) { if (it % 2 == 0) 0.04f else -0.04f }
+    private val header = PidHeader("in.gov.uidai.facerd.nonprod", "1.3.2", "0000abcdef012345", "Android", "34")
+    private val keyPair: KeyPair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
+
+    private fun buildPid(): String =
+        PidBuilder(PidCipher(keyPair.public, ci)).build(embedding, header, staging = true, txnId = txnId, ts = ts)
+
+    private fun pidJson(): JsonObject {
+        val outer = buildPid()
+        return JsonParser.parseString(String(GatewayCrypto.unb64(outer), Charsets.UTF_8)).asJsonObject
+    }
+
+    /**
+     * Golden: output of Mitra's own model classes (CaptureRdRequest, CaptureRequest parsed from
+     * generateFaceRDRequest()'s XML by Jackson 2.15.2, serialised by Gson 2.10.1) with the same
+     * placeholder values. Pins field names, order, int defaults, null dropping and '=' escaping.
+     */
+    @Test fun jsonLayoutMatchesMitraGolden() {
+        val request = CaptureRdRequest(
+            header = PidHeader("APPID", "1.3.2", "DEVICEID", "Android", "34"),
+            pidOptions = PidBuilder.pidOptions(staging = true, txnId = "TXN"),
+            sKey = Skey("CI", "SKEY=="),
+            hmac = "HMAC=",
+            data = Data("J", "DATA+/=")
+        )
+        assertEquals(MITRA_GOLDEN, Gson().toJson(request))
+        assertEquals(
+            """{"timestamp":"2026-12-18T10:20:30","embedding":"EMB+/"}""",
+            Gson().toJson(FaceData(timeStamp = ts, embedding = "EMB+/"))
+        )
+    }
+
+    @Test fun topLevelKeysInMitraOrder() {
+        assertEquals(
+            listOf(
+                "header", "pidOptions", "sKey", "hmac", "data", "isOAEPEnabled", "captureMetaInfo",
+                "checkForLiveness", "computeEmbedding", "audit", "livenessCheckPassed"
+            ),
+            pidJson().keySet().toList()
+        )
+    }
+
+    @Test fun hardcodedFlagsHeaderAndPidOptions() {
+        val json = pidJson()
+        assertTrue(json["isOAEPEnabled"].asBoolean)
+        assertEquals("auditData", json["captureMetaInfo"].asString)
+        assertFalse(json["checkForLiveness"].asBoolean)
+        assertFalse(json["computeEmbedding"].asBoolean)
+        assertFalse(json["audit"].asBoolean)
+        assertTrue(json["livenessCheckPassed"].asBoolean)
+        assertEquals(ci, json["sKey"].asJsonObject["ci"].asString)
+        assertEquals("J", json["data"].asJsonObject["type"].asString)
+
+        val h = json["header"].asJsonObject
+        assertEquals(listOf("appId", "appVer", "deviceId", "deviceOs", "deviceOsVer"), h.keySet().toList())
+        assertEquals("1.3.2", h["appVer"].asString)
+
+        val po = json["pidOptions"].asJsonObject
+        assertEquals("S", po["env"].asString)
+        val opts = po["opts"].asJsonObject
+        assertEquals(3, opts["pType"].asInt)
+        assertEquals(1, opts["pCount"].asInt)
+        assertEquals("2.0", opts["pidVer"].asString)
+        val params = po["custOpts"].asJsonObject["param"].asJsonArray.map {
+            it.asJsonObject["name"].asString to it.asJsonObject["value"].asString
+        }
+        assertEquals(
+            listOf(
+                "txnId" to txnId, "purpose" to "auth", "language" to "en",
+                "cameraUsage" to "B", "auaCode" to "000", "auaName" to "UIDAI"
+            ),
+            params
+        )
+        assertEquals("P", PidBuilder.pidOptions(staging = false, txnId = txnId).env)
+    }
+
+    @Test fun nullFieldsAreDropped() {
+        val po = pidJson()["pidOptions"].asJsonObject
+        assertFalse(po.has("demo"))
+        assertFalse(po.has("bioData"))
+        val faceData = Gson().toJson(FaceData(timeStamp = ts, embedding = "E"))
+        assertFalse(faceData.contains("images"))
+        assertFalse(faceData.contains("rawImage"))
+        assertFalse(faceData.contains("null"))
+    }
+
+    @Test fun outerIsBase64Default() {
+        val outer = buildPid()
+        assertTrue(outer.endsWith("\n"))
+        val lines = outer.trimEnd('\n').split('\n')
+        assertTrue(lines.size > 1)
+        assertTrue(lines.dropLast(1).all { it.length == 76 })
+    }
+
+    @Test fun encryptDecryptRoundTrip() {
+        val json = pidJson()
+        val tsBytes = ts.toByteArray(Charsets.UTF_8)
+        val iv = tsBytes.copyOfRange(tsBytes.size - 12, tsBytes.size)
+        val aad = tsBytes.copyOfRange(tsBytes.size - 16, tsBytes.size)
+
+        // sKey: RSA-OAEP SHA-256 / MGF1-SHA-256, label = IV
+        val sessionKey = Cipher.getInstance("RSA/ECB/OAEPPadding").run {
+            init(
+                Cipher.DECRYPT_MODE, keyPair.private,
+                OAEPParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA256, PSource.PSpecified(iv))
+            )
+            doFinal(GatewayCrypto.unb64(json["sKey"].asJsonObject["value"].asString))
+        }
+        assertEquals(32, sessionKey.size)
+
+        // data: 19-byte timestamp prefix || GCM(IV, AAD)
+        val data = GatewayCrypto.unb64(json["data"].asJsonObject["value"].asString)
+        assertArrayEquals(tsBytes, data.copyOfRange(0, 19))
+        val faceDataJson = gcmDecrypt(sessionKey, data.copyOfRange(19, data.size), iv, aad)
+        assertEquals(
+            """{"timestamp":"$ts","embedding":"${EmbeddingEncoder.encode(embedding)}"}""",
+            String(faceDataJson, Charsets.UTF_8)
+        )
+
+        // hmac: GCM(IV, AAD) of SHA-256(faceData), NO timestamp prefix
+        val hmac = gcmDecrypt(sessionKey, GatewayCrypto.unb64(json["hmac"].asString), iv, aad)
+        assertArrayEquals(GatewayCrypto.sha256(faceDataJson), hmac)
+    }
+
+    @Test fun ivAndAadComeFromTheTimestamp() {
+        val tsBytes = ts.toByteArray(Charsets.UTF_8)
+        assertEquals(19, tsBytes.size)
+        assertArrayEquals("-18T10:20:30".toByteArray(), GatewayCrypto.ivOf(ts))
+
+        val json = pidJson()
+        val sessionKey = Cipher.getInstance("RSA/ECB/OAEPPadding").run {
+            init(
+                Cipher.DECRYPT_MODE, keyPair.private,
+                OAEPParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA256, PSource.PSpecified(GatewayCrypto.ivOf(ts)))
+            )
+            doFinal(GatewayCrypto.unb64(json["sKey"].asJsonObject["value"].asString))
+        }
+        val hmac = GatewayCrypto.unb64(json["hmac"].asString)
+        val iv = "-18T10:20:30".toByteArray()
+        val aad = "6-12-18T10:20:30".toByteArray()
+        assertNotNull(gcmDecrypt(sessionKey, hmac, iv, aad))
+        // Wrong AAD (or none) must fail authentication: AAD really is the last 16 bytes.
+        assertTagFails { gcmDecrypt(sessionKey, hmac, iv, "6-12-18T10:20:31".toByteArray()) }
+        assertTagFails { gcmDecrypt(sessionKey, hmac, iv, null) }
+        // A different timestamp gives a different IV.
+        assertTagFails { gcmDecrypt(sessionKey, hmac, GatewayCrypto.ivOf("2026-12-18T10:20:31"), aad) }
+    }
+
+    @Test fun landmarksParseRequiresAllSixParts() {
+        val full = """{"leftEye":{"leftEyeX":1.0,"leftEyeY":2.0},"rightEye":{"rightEyeX":3.0,"rightEyeY":4.0},
+            |"noseBase":{"noseBaseX":5.0,"noseBaseY":6.0},"mouthLeft":{"mouthLeftX":7.0,"mouthLeftY":8.0},
+            |"mouthRight":{"mouthRightX":9.0,"mouthRightY":10.0},"mouthBottom":{"mouthBottomX":11.0,"mouthBottomY":12.0}}""".trimMargin()
+        assertEquals(3.0, FaceLandmarks.parse(full)!!.rightEye!!.rightEyeX, 0.0)
+        assertNull(FaceLandmarks.parse(full.replace(""","mouthBottom":{"mouthBottomX":11.0,"mouthBottomY":12.0}""", "")))
+        assertNull(FaceLandmarks.parse("not json"))
+        assertNull(FaceLandmarks.parse(""))
+    }
+
+    private fun gcmDecrypt(key: ByteArray, ct: ByteArray, iv: ByteArray, aad: ByteArray?): ByteArray =
+        Cipher.getInstance("AES/GCM/NoPadding").run {
+            init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
+            if (aad != null) updateAAD(aad)
+            doFinal(ct)
+        }
+
+    private fun assertTagFails(block: () -> Unit) {
+        try {
+            block()
+            throw AssertionError("expected AEADBadTagException")
+        } catch (expected: AEADBadTagException) {
+        }
+    }
+
+    private companion object {
+        // Gson's default HTML-escaping writes '=' as the six characters backslash-u-0-0-3-d,
+        // exactly as Mitra's PID does; built at runtime so no tool or compiler can unescape it.
+        val ESCAPED_EQ = '\\' + "u003d"
+
+        val MITRA_GOLDEN = MITRA_GOLDEN_TEMPLATE.replace("<EQ>", ESCAPED_EQ)
+
+        const val MITRA_GOLDEN_TEMPLATE =
+            """{"header":{"appId":"APPID","appVer":"1.3.2","deviceId":"DEVICEID","deviceOs":"Android","deviceOsVer":"34"},""" +
+                """"pidOptions":{"ver":"1.0","env":"S","opts":{"fCount":0,"fType":0,"iCount":0,"iType":0,"pCount":1,"pType":3,""" +
+                """"format":0,"pidVer":"2.0","timeout":0,"otp":"","wadh":"","posh":""},"custOpts":{"param":[""" +
+                """{"name":"txnId","value":"TXN"},{"name":"purpose","value":"auth"},{"name":"language","value":"en"},""" +
+                """{"name":"cameraUsage","value":"B"},{"name":"auaCode","value":"000"},{"name":"auaName","value":"UIDAI"}]}},""" +
+                """"sKey":{"ci":"CI","value":"SKEY<EQ><EQ>"},"hmac":"HMAC<EQ>","data":{"type":"J","value":"DATA+/<EQ>"},""" +
+                """"isOAEPEnabled":true,"captureMetaInfo":"auditData","checkForLiveness":false,"computeEmbedding":false,""" +
+                """"audit":false,"livenessCheckPassed":true}"""
+    }
+}
```

#### `Decisions.md`

```diff
diff --git a/Decisions.md b/Decisions.md
index 125f408..f7cbbd8 100644
--- a/Decisions.md
+++ b/Decisions.md
@@ -1,5 +1,56 @@
 # Decisions
 
+## 2026-12-18 — Part 3: face auth / TOKENUPGRADE (align → embed → PID → TOKENUPGRADE)
+
+**Decision:** Port Mitra's onboarding TOKENUPGRADE (reference:
+Mitra `docs/tokenupgrade_report.md`). `FaceAuthUseCase.authenticate(uid, Captured)`
+runs: liveness check → `FaceLandmarks.parse(keyJson)` → `FaceAligner`
+(ArcFace 5-point template ×300/112, `estimateAffinePartial2D`, `warpAffine`
+300×300) → `FaceEmbedder` (112×112 RGB NHWC, `(x/255−0.5)/0.5`,
+original + flipped averaged, L2-normalised, 512 floats) → `PidBuilder`
+(report §6, one timestamp for FaceData / IV / AAD / 19-byte data prefix /
+hmac) → `FaceAuthRepository.tokenUpgrade` (Bearer L0 `sessionToken`,
+`isMinor=false`; stores `sessionTokenL1` / `refreshTokenL1`, clears them on
+error). The Dashboard calls it after Face Capture succeeds with
+`FACE_TEST_UID` (debug only) and logs only status / error code / requestId
+(tag `FaceAuth`).
+
+**Dependencies:** OpenCV = Mitra's `openCVLibrary343-releaseInternal.aar`
+(Java wrapper only) served as `com.uidai:opencv:3.4.3` from `local-repo`,
+plus Mitra's `libopencv_java3.so` (arm64-v8a 64 KB-aligned, armeabi-v7a) in
+`capture/src/main/jniLibs`; ~29 MB of native code. TFLite stays 2.17.0
+(same as Mitra). `embedding_model_v002.txt` (24,348,752 bytes, AES-GCM)
+copied into `capture/src/main/assets`; it is decrypted in memory with the
+key/IV from `ModelKeyStore` (the same DEVICEREGISTRATION key the liveness
+model uses). All copies are byte-identical to Mitra's; Mitra was only read.
+
+**Expired FaceRD certificates (Mitra report F1):** the PID session key is
+encrypted under Mitra's ACTIVE certs, both expired: staging
+`OU=AuthStaging25082025` (notAfter 2025-08-25, `ci=20250825`) and prod
+e-Mudhra (notAfter 2025-09-23, `ci=20250923`). Our `GatewayCerts.PID_STAGING`
+/ `PID_PROD` are byte-identical to them (SHA-256 checked). Neither we nor
+Mitra check `notAfter`. Mitra has newer certs only as commented-out lines
+(staging `AuthStaging11082030`, prod UIDAI 2028); we did not switch, to keep
+parity with what the server currently accepts from Mitra. **Ask backend which
+cert / `ci` they decrypt with**; prod stays a TODO in `GatewayCerts`.
+
+**Deviations from Mitra (fail fast instead of silent bad data):** model load
+is a suspend `init()` the caller awaits (F3); missing keys, decrypt failure,
+unreadable asset, TFLite rejection, NaN or all-zero output, missing OpenCV
+or an empty affine transform are typed `FaceAuthException`s; no OpenCV
+Manager fallback; no LensHub gate; no analytics; the PID, embedding, UID and
+tokens are never logged, and the debug Chucker / `FaceGwHttp` loggers now
+redact `Authorization`. `pidOptions` is built directly instead of via
+Jackson XML; `PidBuilderTest` pins it to a golden string produced by
+Mitra's own classes (Jackson 2.15.2 + Gson 2.10.1). Details in
+`docs/part3_tokenupgrade_report.md`.
+
+**Verified:** `:app:assembleDebug`, `test` (23 tests, 0 failures) and
+`:capture:compileReleaseKotlin` pass; the APK contains both `.so` files and
+the model (stored). **Not run on a device or against staging yet.**
+
+---
+
 ## 2026-12-18 — Compose BOM 2025.08.00 (Compose runtime 1.9.0) for faceRdModule 1.0.1
 
 **Decision:** `composeBom` `2024.12.01` → `2025.08.00` in
```

#### `local-repo/com/uidai/opencv/3.4.3/opencv-3.4.3.pom`

```diff
diff --git a/local-repo/com/uidai/opencv/3.4.3/opencv-3.4.3.pom b/local-repo/com/uidai/opencv/3.4.3/opencv-3.4.3.pom
new file mode 100644
index 0000000..33f420f
--- /dev/null
+++ b/local-repo/com/uidai/opencv/3.4.3/opencv-3.4.3.pom
@@ -0,0 +1,10 @@
+<?xml version="1.0" encoding="UTF-8"?>
+<project xmlns="http://maven.apache.org/POM/4.0.0"
+         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
+         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 http://maven.apache.org/xsd/maven-4.0.0.xsd">
+  <modelVersion>4.0.0</modelVersion>
+  <groupId>com.uidai</groupId>
+  <artifactId>opencv</artifactId>
+  <version>3.4.3</version>
+  <packaging>aar</packaging>
+</project>
```

## 4. Deviations from Mitra and why

| # | Mitra | Here | Why |
|---|---|---|---|
| 1 | Model loads asynchronously and nothing waits; before it loads, `interpreter?.run` is a no-op that returns 512 zeros, which become NaN after L2 (report F3) | `FaceEmbedder.init()` is a suspend function the use case **awaits**; `embed()` throws `ModelNotLoaded` if called first | Fail fast; Mitra can send an all-NaN embedding |
| 2 | No output validation | Raw model output with NaN or all zeros, or a final norm of 0/NaN, gives `InvalidEmbedding` | Same reason (F3) |
| 3 | `loadModelFile` returns null on any failure, so the interpreter stays null | Typed errors: `ModelKeysMissing`, `ModelDecryptFailed` (GCM/OOM), `ModelLoadFailed` (asset IO, TFLite rejects the buffer) | Fail fast on crypto/model errors |
| 4 | Key alias uses Mitra's app version (`SecretKey1/<flavor>/v<appVersion>`), so the key is lost after an app update (F4) | `ModelKeyStore` alias with `MODEL_APP_VERSION` (`1.0.0`), the same DEVICEREGISTRATION key the liveness model uses | Same key value; avoids F4 |
| 5 | Asset read with `available()` + a single `read()` | `readBytes()` | `available()` isn't guaranteed to be the full length |
| 6 | If OpenCV `initDebug()` fails, falls back to OpenCV Manager (`initAsync`); `inputBuffer!!` throws an NPE | No Manager fallback; `OpenCvNotLoaded` | We don't ship OpenCV Manager; fail fast |
| 7 | An empty affine transform goes straight to `warpAffine`, which throws inside OpenCV | `AlignmentFailed` before `warpAffine` | Fail fast with a typed error |
| 8 | `pidOptions` comes from an XML string parsed by Jackson `XmlMapper` | Built directly in `PidBuilder.pidOptions` | No Jackson XML dependency; the golden test proves the JSON is identical |
| 9 | PID `txnId` is a UUID fixed per ViewModel, so it is reused across retries (F6) | Fresh UUID per `authenticate()` call | No ViewModel-scoped request; still a UUID in `custOpts`, not the X-Request-ID |
| 10 | `LensHub.align(...)` gate in `formCaptureRequest` (Mitra's device-integrity policy) can throw `FrameRejected` | Not ported | Separate security subsystem, not part of the PID wire format |
| 11 | Analytics events receive the full `pidRequest`; the success log prints the tokens; the PID JSON is logged | No analytics; no PID, embedding, UID or token logs. TOKENUPGRADE has no `dbg()` calls, and the debug Chucker / `FaceGwHttp` loggers now redact `Authorization` | Task rules |
| 12 | On success, stores whatever tokens come back | An empty `sessionToken`/`refreshToken` is an error, and the L1 tokens are cleared | Fail fast |
| 13 | Bitmaps/Mats aren't released; key material isn't wiped | Mats released, bitmaps recycled; model key/IV/plaintext and the embedding array zeroed after use | Hygiene; doesn't change output |
| 14 | `isMinor` param ignored, hardcoded `false`; `vid` unset (F2) | Same: `isMinor=false`, `vid` unset | Parity, as requested |
| 15 | `appVer` `"1.3.2"` hardcoded (F5) | Same (`FaceConfig.PID_APP_VER`) | Parity |

**Expired certificates (report F1):** the PID session key is encrypted under expired certs, exactly as in Mitra: staging `ci=20250825` (notAfter 2025-08-25) and prod `ci=20250923` (notAfter 2025-09-23). Nothing checks `notAfter`. Mitra's newer certs exist only as commented-out lines (staging `AuthStaging11082030`, notAfter 2030-08-11; prod `CN=UIDAI`, notAfter 2028-08-13). I kept the active ones because that's what the server currently accepts from Mitra. **Backend needs to confirm which cert / `ci` it decrypts with**, and prod is a TODO.

## 5. Build and tests

| Command | Result |
|---|---|
| `./gradlew :app:assembleDebug` | **PASS**, no new warnings in the Part 3 code |
| `./gradlew test` (`:capture:testDebugUnitTest`) | **PASS: 23 tests, 0 failures, 0 errors, 0 skipped** |
| `./gradlew :capture:compileReleaseKotlin` | **PASS** |

| Suite | Tests | Result |
|---|---|---|
| `PidBuilderTest` (new) | 8 | 8 passed |
| `EmbeddingEncoderTest` (new) | 4 | 4 passed |
| `GatewayCryptoTest` | 8 | 8 passed |
| `FaceConfigTest` | 2 | 2 passed |
| `ExampleUnitTest` | 1 | 1 passed |

What the new tests cover:
- **Embedding blob:** 2112 bytes; header `FIE0001000101000000002048` + 39 × `0`; 512 little-endian floats at offset 64; NO_WRAP; a 511-float input is rejected.
- **PID JSON:** matches the Mitra golden string; top-level and header key order; hardcoded flags; `env` S/P; `pType=3`, `pCount=1`, `pidVer=2.0`; the six `custOpts` params in order; `demo`, `bioData`, `images` and `rawImage` dropped; outer Base64.DEFAULT has 76-character lines and a trailing newline.
- **Round-trip with a generated RSA-2048 key:** `sKey` unwraps with RSA-OAEP SHA-256/MGF1-SHA-256 and label = IV; `data` starts with the 19 timestamp bytes, then GCM(IV, AAD) of `{"timestamp","embedding"}`; `hmac` decrypts, with no prefix, to SHA-256 of that same FaceData JSON.
- **IV/AAD:** IV is the last 12 bytes of the timestamp and AAD the last 16; decryption fails with the wrong AAD, with no AAD, or with a different timestamp's IV.

APK (debug): it contains `lib/arm64-v8a/libopencv_java3.so`, `lib/armeabi-v7a/libopencv_java3.so` and `assets/embedding_model_v002.txt` (stored), alongside `faceliveness_v5.0.0.txt`.

**Not done:** nothing has run on a device or against the staging gateway. OpenCV loading, model decryption with real DEVICEREGISTRATION keys, embedding quality and the TOKENUPGRADE response are all unverified at runtime. The release build with R8 wasn't checked either; it's disabled in `:capture` (`isMinifyEnabled = false`).

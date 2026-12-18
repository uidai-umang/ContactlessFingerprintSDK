# faceRdModule AAR v5 update report

Date: 2026-12-18 · Branch: `feature/face_auth`

## 1. AAR check

New: `~/Desktop/faceRdModule-v1-design-final.aar`, copied to `local-repo/com/uidai/facerd/1.0.1/facerd-1.0.1.aar` (SHA-256 `a94447b9…f51c0` for both files, so the copy is identical).
Old: `facerd-1.0.0.aar` (SHA-256 `3672560e…bfa00`, read from `HEAD` because it is deleted from the working tree).

`unzip -l <aar> | grep -iE "faceliveness|embedding"`:

| AAR | Output |
|---|---|
| old 1.0.0 | `  4139432  02-01-1980 00:00   assets/faceliveness_v4.0.0.txt` |
| new 1.0.1 | `  6092612  02-01-1980 00:00   assets/faceliveness_v5.0.0.txt` |

- **faceliveness:** the new AAR contains `faceliveness_v5.0.0.txt` (6,092,612 bytes), which replaces `faceliveness_v4.0.0.txt` (4,139,432 bytes). Confirmed.
- **embedding\*:** neither AAR has an `embedding*` entry, either as a top-level AAR entry or inside `classes.jar`.
- AAR size: 4,645,338 → 6,713,147 bytes.

## 2. Changed files

Four files that were already modified before this task (`GatewayCaller.kt`, `GatewayRequestFactory.kt`, `FaceGatewayModule.kt`, `FaceAuthRepositoryImpl.kt`) were **not** touched and are not listed here. This report (`docs/aar_v5_update_report.md`) is also new.

| File | Reason |
|---|---|
| `local-repo/com/uidai/facerd/1.0.1/facerd-1.0.1.aar` (new) | New faceRdModule AAR (liveness model v5.0.0), copied byte-for-byte from the Desktop file. |
| `local-repo/com/uidai/facerd/1.0.1/facerd-1.0.1.pom` (new) | Minimal POM for 1.0.1, as requested. 1.0.0 had none, and `metadataSources { artifact() }` ignores it. |
| `local-repo/com/uidai/facerd/1.0.0/facerd-1.0.0.aar` (deleted) | Old AAR (liveness v4.0.0), replaced by 1.0.1. |
| `capture/build.gradle.kts` | Depend on `com.uidai:facerd:1.0.1@aar`; `compileSdk` 36 → 37, which the new AAR requires. |
| `app/build.gradle.kts` | `compileSdk` 36 → 37 (new AAR requires it); comment now names `faceliveness_v5.0.0.txt`. |
| `gradle/libs.versions.toml` | CameraX 1.4.2 → 1.6.1: the AAR calls a `Camera2CameraInfo` API that only exists in newer CameraX. |
| `capture/src/main/res/drawable/button_camera_flip.png` (deleted) | Old shim; the AAR now ships `button_camera_flip.xml`, and this png would have overridden it. |
| `capture/src/main/java/app/gov/uidai/face/capture/FaceCaptureContract.kt` | Pass the new `AppVersionName` extra with the same value as `AppVersion`. |
| `capture/src/main/java/app/gov/uidai/face/config/FaceConfig.kt` | `STAGING_HOST` constant and `stagingOtp`, gated on debug + staging host. |
| `capture/src/debug/java/app/gov/uidai/face/config/StagingOtp.kt` (new) | Debug-only source set that holds the staging OTP constant. |
| `capture/src/release/java/app/gov/uidai/face/config/StagingOtp.kt` (new) | Release copy: `null`, so release builds contain no OTP constant. |
| `capture/src/main/java/app/gov/uidai/face/ui/FaceRegistrationViewModel.kt` | Submit the staging OTP automatically once DEVICEVERIFY returns a txnId; expose `autoSubmitsOtp`. |
| `capture/src/main/java/app/gov/uidai/registration/ui/dashboard/DashboardRoute.kt` | Skip starting the SMS User Consent listener when the OTP is auto-submitted. |
| `capture/src/test/java/app/gov/uidai/face/config/FaceConfigTest.kt` (new) | Unit tests for the `stagingOtp` gate. |
| `Decisions.md` | Decision-log entry for this change. The diff shows only my entry; the file also has an earlier uncommitted entry that isn't from this task. |

### Diffs

Binary files (the two AARs and the png) have no text diff, so git shows only `Binary files … differ`.

#### `local-repo/com/uidai/facerd/1.0.1/facerd-1.0.1.aar` (new)

```diff
diff --git a/local-repo/com/uidai/facerd/1.0.1/facerd-1.0.1.aar b/local-repo/com/uidai/facerd/1.0.1/facerd-1.0.1.aar
new file mode 100644
index 0000000..d11cd92
Binary files /dev/null and b/local-repo/com/uidai/facerd/1.0.1/facerd-1.0.1.aar differ
```

#### `local-repo/com/uidai/facerd/1.0.1/facerd-1.0.1.pom` (new)

```diff
diff --git a/local-repo/com/uidai/facerd/1.0.1/facerd-1.0.1.pom b/local-repo/com/uidai/facerd/1.0.1/facerd-1.0.1.pom
new file mode 100644
index 0000000..c4e9428
--- /dev/null
+++ b/local-repo/com/uidai/facerd/1.0.1/facerd-1.0.1.pom
@@ -0,0 +1,10 @@
+<?xml version="1.0" encoding="UTF-8"?>
+<project xmlns="http://maven.apache.org/POM/4.0.0"
+         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
+         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 http://maven.apache.org/xsd/maven-4.0.0.xsd">
+  <modelVersion>4.0.0</modelVersion>
+  <groupId>com.uidai</groupId>
+  <artifactId>facerd</artifactId>
+  <version>1.0.1</version>
+  <packaging>aar</packaging>
+</project>
```

#### `local-repo/com/uidai/facerd/1.0.0/facerd-1.0.0.aar` (deleted)

```diff
diff --git a/local-repo/com/uidai/facerd/1.0.0/facerd-1.0.0.aar b/local-repo/com/uidai/facerd/1.0.0/facerd-1.0.0.aar
deleted file mode 100644
index b6fd479..0000000
Binary files a/local-repo/com/uidai/facerd/1.0.0/facerd-1.0.0.aar and /dev/null differ
```

#### `capture/build.gradle.kts`

```diff
diff --git a/capture/build.gradle.kts b/capture/build.gradle.kts
index 2485c54..ca6a42c 100644
--- a/capture/build.gradle.kts
+++ b/capture/build.gradle.kts
@@ -15,7 +15,7 @@ plugins {
 
 android {
     namespace = "app.gov.uidai.capture"
-    compileSdk = 36
+    compileSdk = 37
 
     defaultConfig {
         minSdk = 28
@@ -235,7 +235,7 @@ dependencies {
     implementation(libs.play.services.auth.api.phone)
 
     // Face capture (Mitra faceRdModule AAR, served from /local-repo)
-    implementation("com.uidai:facerd:1.0.0@aar")
+    implementation("com.uidai:facerd:1.0.1@aar")
     implementation(project(":facerd-compat"))
     implementation(libs.mlkit.face.detection)
     implementation(libs.guava)
```

#### `app/build.gradle.kts`

```diff
diff --git a/app/build.gradle.kts b/app/build.gradle.kts
index f1c342b..8382f12 100644
--- a/app/build.gradle.kts
+++ b/app/build.gradle.kts
@@ -8,7 +8,7 @@ plugins {
 
 android {
     namespace = "in.gov.uidai.contactlessfingersdk"
-    compileSdk = 36
+    compileSdk = 37
 
     defaultConfig {
         applicationId = "in.gov.uidai.contactlessfingersdk_sita"
@@ -33,7 +33,7 @@ android {
         targetCompatibility = JavaVersion.VERSION_11
     }
 
-    // faceRdModule AAR opens its liveness model (faceliveness_v4.0.0.txt) with openFd (same as Mitra).
+    // faceRdModule AAR opens its liveness model (faceliveness_v5.0.0.txt) with openFd (same as Mitra).
     androidResources {
         noCompress += "txt"
     }
```

#### `gradle/libs.versions.toml`

```diff
diff --git a/gradle/libs.versions.toml b/gradle/libs.versions.toml
index 2b384c4..a2519d2 100644
--- a/gradle/libs.versions.toml
+++ b/gradle/libs.versions.toml
@@ -1,6 +1,6 @@
 [versions]
 agp = "9.2.1"
-cameraCore = "1.4.2"
+cameraCore = "1.6.1"
 firebaseBom = "34.4.0"
 firebaseCrashlytics = "3.0.6"
 googleServices = "4.4.4"
```

#### `capture/src/main/res/drawable/button_camera_flip.png` (deleted)

```diff
diff --git a/capture/src/main/res/drawable/button_camera_flip.png b/capture/src/main/res/drawable/button_camera_flip.png
deleted file mode 100644
index dd56d48..0000000
Binary files a/capture/src/main/res/drawable/button_camera_flip.png and /dev/null differ
```

#### `capture/src/main/java/app/gov/uidai/face/capture/FaceCaptureContract.kt`

```diff
diff --git a/capture/src/main/java/app/gov/uidai/face/capture/FaceCaptureContract.kt b/capture/src/main/java/app/gov/uidai/face/capture/FaceCaptureContract.kt
index 02451bb..60cf366 100644
--- a/capture/src/main/java/app/gov/uidai/face/capture/FaceCaptureContract.kt
+++ b/capture/src/main/java/app/gov/uidai/face/capture/FaceCaptureContract.kt
@@ -42,6 +42,7 @@ class FaceCaptureContract(
         clearImage()
         return Intent(context, FaceAuthPreviewActivity::class.java)
             .putExtra(APP_VERSION, FaceConfig.MODEL_APP_VERSION)
+            .putExtra(APP_VERSION_NAME, FaceConfig.MODEL_APP_VERSION)
             .putExtra(FLAVOR, config.flavor)
             .putExtra(TXN_ID, input.txnId)
             .putExtra(DATE_TIME, SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ENGLISH).format(Date()))
@@ -96,6 +97,7 @@ class FaceCaptureContract(
     // Values copied from com.uidai.facedetection.utils.Constants.
     private companion object {
         const val APP_VERSION = "AppVersion"
+        const val APP_VERSION_NAME = "AppVersionName"
         const val FLAVOR = "Flavor"
         const val TXN_ID = "TxnId"
         const val DATE_TIME = "DateAndTime"
```

#### `capture/src/main/java/app/gov/uidai/face/config/FaceConfig.kt`

```diff
diff --git a/capture/src/main/java/app/gov/uidai/face/config/FaceConfig.kt b/capture/src/main/java/app/gov/uidai/face/config/FaceConfig.kt
index 2e6de1c..acb6652 100644
--- a/capture/src/main/java/app/gov/uidai/face/config/FaceConfig.kt
+++ b/capture/src/main/java/app/gov/uidai/face/config/FaceConfig.kt
@@ -1,8 +1,11 @@
 package app.gov.uidai.face.config
 
+import app.gov.uidai.capture.BuildConfig
+import java.net.URI
+
 data class FaceConfig(val staging: Boolean) {
     val baseUrl: String
-        get() = if (staging) "https://pehchaanstage.uidai.gov.in:443/"
+        get() = if (staging) "https://$STAGING_HOST:443/"
         else "https://operatormitra.uidai.gov.in:443/"
 
     val pidAppId: String
@@ -15,7 +18,15 @@ data class FaceConfig(val staging: Boolean) {
     val flavor: String
         get() = if (staging) "staging" else "prod"
 
+    /**
+     * Debug builds against the staging host only: OTP submitted right after DEVICEVERIFY instead of
+     * reading the SMS. Null otherwise, so production keeps the SMS User Consent path.
+     */
+    val stagingOtp: String?
+        get() = StagingOtp.CODE.takeIf { BuildConfig.DEBUG && URI(baseUrl).host == STAGING_HOST }
+
     companion object {
+        const val STAGING_HOST = "pehchaanstage.uidai.gov.in"
         const val X_VERSION = "a-1.3.8"
         const val PID_APP_VER = "1.3.2"
         /** faceRdModule "AppVersion" extra; selects the model key/IV aliases. */
```

#### `capture/src/debug/java/app/gov/uidai/face/config/StagingOtp.kt` (new)

```diff
diff --git a/capture/src/debug/java/app/gov/uidai/face/config/StagingOtp.kt b/capture/src/debug/java/app/gov/uidai/face/config/StagingOtp.kt
new file mode 100644
index 0000000..ed025e2
--- /dev/null
+++ b/capture/src/debug/java/app/gov/uidai/face/config/StagingOtp.kt
@@ -0,0 +1,6 @@
+package app.gov.uidai.face.config
+
+/** Debug-only: the fixed OTP the staging gateway accepts. The release source set has no value. */
+internal object StagingOtp {
+    val CODE: String? = "123456"
+}
```

#### `capture/src/release/java/app/gov/uidai/face/config/StagingOtp.kt` (new)

```diff
diff --git a/capture/src/release/java/app/gov/uidai/face/config/StagingOtp.kt b/capture/src/release/java/app/gov/uidai/face/config/StagingOtp.kt
new file mode 100644
index 0000000..a407b0f
--- /dev/null
+++ b/capture/src/release/java/app/gov/uidai/face/config/StagingOtp.kt
@@ -0,0 +1,6 @@
+package app.gov.uidai.face.config
+
+/** Release builds never auto-submit an OTP; see the debug source set. */
+internal object StagingOtp {
+    val CODE: String? = null
+}
```

#### `capture/src/main/java/app/gov/uidai/face/ui/FaceRegistrationViewModel.kt`

```diff
diff --git a/capture/src/main/java/app/gov/uidai/face/ui/FaceRegistrationViewModel.kt b/capture/src/main/java/app/gov/uidai/face/ui/FaceRegistrationViewModel.kt
index db149ab..cbcd34b 100644
--- a/capture/src/main/java/app/gov/uidai/face/ui/FaceRegistrationViewModel.kt
+++ b/capture/src/main/java/app/gov/uidai/face/ui/FaceRegistrationViewModel.kt
@@ -2,6 +2,7 @@ package app.gov.uidai.face.ui
 
 import androidx.lifecycle.ViewModel
 import androidx.lifecycle.viewModelScope
+import app.gov.uidai.face.config.FaceConfig
 import app.gov.uidai.face.data.remote.network.GatewayError
 import app.gov.uidai.face.usecase.FaceRegistrationUseCase
 import app.gov.uidai.registration.data.remote.network.ApiResult
@@ -23,9 +24,13 @@ sealed interface FaceRegistrationUiState {
 
 @HiltViewModel
 class FaceRegistrationViewModel @Inject constructor(
-    private val faceRegistrationUseCase: FaceRegistrationUseCase
+    private val faceRegistrationUseCase: FaceRegistrationUseCase,
+    private val config: FaceConfig
 ) : ViewModel() {
 
+    /** True when the OTP is submitted automatically (debug + staging), so no SMS listener is needed. */
+    val autoSubmitsOtp: Boolean get() = config.stagingOtp != null
+
     private val _uiState = MutableStateFlow<FaceRegistrationUiState>(FaceRegistrationUiState.Idle)
     val uiState = _uiState.asStateFlow()
 
@@ -40,7 +45,10 @@ class FaceRegistrationViewModel @Inject constructor(
         _uiState.update { FaceRegistrationUiState.SendingOtp }
         viewModelScope.launch {
             when (val result = faceRegistrationUseCase.sendOtp(uid, mobile)) {
-                is ApiResult.Success -> _uiState.update { FaceRegistrationUiState.AwaitingOtp(result.data.txnId) }
+                is ApiResult.Success -> {
+                    _uiState.update { FaceRegistrationUiState.AwaitingOtp(result.data.txnId) }
+                    config.stagingOtp?.let(::onOtpReceived)
+                }
                 is ApiResult.Error -> fail(result)
             }
         }
```

#### `capture/src/main/java/app/gov/uidai/registration/ui/dashboard/DashboardRoute.kt`

```diff
diff --git a/capture/src/main/java/app/gov/uidai/registration/ui/dashboard/DashboardRoute.kt b/capture/src/main/java/app/gov/uidai/registration/ui/dashboard/DashboardRoute.kt
index 6108720..bd190b6 100644
--- a/capture/src/main/java/app/gov/uidai/registration/ui/dashboard/DashboardRoute.kt
+++ b/capture/src/main/java/app/gov/uidai/registration/ui/dashboard/DashboardRoute.kt
@@ -311,7 +311,7 @@ private fun rememberFaceRegisterDebug(
         if (uid.isBlank() || mobile.isBlank()) {
             Toast.makeText(context, "Set FACE_TEST_UID / FACE_TEST_MOBILE in local.properties", Toast.LENGTH_SHORT).show()
         } else {
-            otpConsent.start()
+            if (!viewModel.autoSubmitsOtp) otpConsent.start()
             viewModel.sendOtp(uid, mobile)
         }
     }
```

#### `capture/src/test/java/app/gov/uidai/face/config/FaceConfigTest.kt` (new)

```diff
diff --git a/capture/src/test/java/app/gov/uidai/face/config/FaceConfigTest.kt b/capture/src/test/java/app/gov/uidai/face/config/FaceConfigTest.kt
new file mode 100644
index 0000000..d787b43
--- /dev/null
+++ b/capture/src/test/java/app/gov/uidai/face/config/FaceConfigTest.kt
@@ -0,0 +1,20 @@
+package app.gov.uidai.face.config
+
+import app.gov.uidai.capture.BuildConfig
+import org.junit.Assert.assertNull
+import org.junit.Assert.assertTrue
+import org.junit.Test
+
+class FaceConfigTest {
+
+    @Test
+    fun stagingOtp_onlyInDebugAgainstStagingHost() {
+        val staging = FaceConfig(staging = true).stagingOtp
+        if (BuildConfig.DEBUG) assertTrue(staging?.matches(Regex("\\d{6}")) == true) else assertNull(staging)
+    }
+
+    @Test
+    fun stagingOtp_neverForProduction() {
+        assertNull(FaceConfig(staging = false).stagingOtp)
+    }
+}
```

#### `Decisions.md`

```diff
--- a/Decisions.md
+++ b/Decisions.md
@@ -1,5 +1,54 @@
 # Decisions
 
+## 2026-12-18 — faceRdModule AAR 1.0.1 (liveness v5), AppVersionName, staging auto-OTP
+
+**Decision:** `local-repo/com/uidai/facerd/1.0.1/facerd-1.0.1.aar` is
+Mitra's `faceRdModule-v1-design-final.aar` (`assets/faceliveness_v5.0.0.txt`,
+replacing v4.0.0); 1.0.0 is deleted and `:capture` depends on
+`com.uidai:facerd:1.0.1@aar`. A minimal `.pom` sits beside it (1.0.0 had
+none; `metadataSources { artifact() }` ignores it). `FaceCaptureContract`
+also passes `AppVersionName` (new `Constants.APP_VERSION_NAME`) with the
+same `FaceConfig.MODEL_APP_VERSION`; the model key aliases
+(`SecretKey1/<flavor>/v<AppVersion>`, `IVString1/v<AppVersion>`) are
+unchanged in the new bytecode, so `ModelKeyStore` still matches.
+
+**The new AAR needed:**
+- `compileSdk` 37 in `:app` and `:capture` (its `aar-metadata.properties`
+  has `minCompileSdk=37`; `checkDebugAarMetadata` fails on 36). `targetSdk`
+  stays 36.
+- CameraX 1.4.2 → 1.6.1 (`cameraCore` in libs.versions.toml; also used by
+  the finger capture). `putCameraData` (capture success path) calls
+  `Camera2CameraInfo.Companion.from(...)` and reads the `cameraId` field,
+  which only exist since camera-camera2 moved to Kotlin; on 1.4.2 the build
+  passes but the result crashes with `NoClassDefFoundError`. All 56 CameraX
+  member refs in the AAR resolve against 1.6.1, and every class it references
+  is in the debug APK's dex.
+- `capture/src/main/res/drawable/button_camera_flip.png` removed: the AAR now
+  ships `button_camera_flip.xml`, and our png would have overridden it.
+
+**Now unused, kept:** the new AAR no longer references
+`AadhaarComposablesUtilityKt`, `in.gov.uidai.pehchaan.utility.R` or
+`utility.theme.AadhaarColors` (checked with javap), so
+`AadhaarComposablesUtility.kt`, `utility/theme/AadhaarColors.kt` and
+`:facerd-compat` can be removed in a follow-up (that also drops the
+"publish `:facerd-compat` with `:capture`" requirement).
+
+**Staging auto-OTP:** `FaceConfig.stagingOtp` is non-null only when
+`BuildConfig.DEBUG` and the base URL host is `pehchaanstage.uidai.gov.in`.
+The value comes from `StagingOtp` in `capture/src/debug` ("123456"); the
+`capture/src/release` copy is `null`, so the constant is not in release
+builds. `FaceRegistrationViewModel` submits it right after DEVICEVERIFY
+returns the txnId, and `DashboardRoute` skips `otpConsent.start()` when
+`autoSubmitsOtp`. Production and release keep SMS User Consent unchanged.
+
+**Verified:** `:app:assembleDebug`, `:capture:testDebugUnitTest` (11 tests,
+incl. new `FaceConfigTest`) and `:capture:compileReleaseKotlin` pass;
+`faceliveness_v5.0.0.txt` is stored uncompressed in the APK. Not run on a
+device. The AAR's debug image saving needs its own `BuildConfig.DEBUG` plus a
+`saveDebugImages` extra we do not pass, so it stays off.
+
+---
+
 ## 2026-12-17 — DEBUG-only network inspection on the face gateway (staging diagnosis)
 
 **Decision:** Debug builds add Chucker and `HttpLoggingInterceptor` (BODY,
```

## 3. New AAR differences (1.0.1 vs 1.0.0)

### Manifest
| | 1.0.0 | 1.0.1 |
|---|---|---|
| `uses-sdk minSdkVersion` | 28 | **21** |

Nothing else changed: the `CAMERA` permission, the `camera.autofocus` feature and the exported `FaceAuthPreviewActivity` (portrait, `@style/Theme.Demo`) are the same. Our `minSdk` stays 28.

### AAR metadata (`META-INF/com/android/build/gradle/aar-metadata.properties`)
`minCompileSdk` 1 → **37** (new `minCompileMinorSdk=0`). This caused build error 1 below.

### Classes (`classes.jar`)
- **Added:** `CircleState`, `Readiness`, `FaceAuthPreviewActivityKt`, `domain/CaptureRejectionReason`, `facedetector/MultiFaceChecker` (+`Companion`), `ui/AadhaarColors`, `ui/AadhaarComposablesKt` (+`ComposableSingletons`), `utils/CameraField`, `utils/DebugImageSaver`, `utils/DeviceTiltMonitor` (+`Companion`, `Status`), `utils/FramePerf` (+`Stat`), `utils/ImageQuality`, `utils/LanguageHelper`, `utils/UtilsKt`, plus new `FaceAuthPreviewActivity` inner lambdas (`dispatchResult`, `requestFocusOnFace`, `saveDebugCapture`, `scoreLiveness`, `allFramesMetadata`, `WhenMappings`).
- **Removed:** the `FaceAuthPreviewActivity$onCreate$1/$2` and `$sam$androidx_lifecycle_Observer$0` lambdas (the observer moved to `FaceAuthPreviewActivityKt`).
- **External references removed:** the AAR no longer uses Mitra's `AadhaarComposablesUtilityKt`, `in.gov.uidai.pehchaan.utility.R` / `R$color` or `in.gov.uidai.pehchaan.utility.theme.AadhaarColors`; it now has its own `ui/` versions. The only new external reference is `org.json.JSONArray` (part of the Android framework).
- The Kotlin module file was renamed `faceRdModule-v-design-changes_debug.kotlin_module` → `faceRdModule.kotlin_module`.

### Intent extras
New keys in `utils.Constants`: `AppVersionName`, `AllFrames`, `CameraProperties`, `FrameCount`, `FrameMetadata`, `isLivenessPassed`, `keyFrame1`, `keyFrame2`, `language`, `Motion`, `saveDebugImages`; `LIVENESS_MODEL_NAME` is now `faceliveness_v5.0.0.txt`.

Extras the Activity reads and writes, compared with 1.0.0. I found these by scanning the bytecode for the string constant just before each `Intent.get*Extra` / `putExtra` call, so treat the list as approximate:
- **Newly read:** `AppVersionName` (we now pass it), `CameraProperties`, `FrameMetadata`, `language`, `saveDebugImages` (we pass none of the last four, so the AAR uses its defaults).
- **Newly returned:** `AllFrames`, `CameraProperties`, `FrameCount`, `FrameMetadata`, `isLivenessPassed`, `tiltMonitor`. `FaceCaptureContract` doesn't read these yet.
- The model key aliases are unchanged (`SecretKey1/<flavor>/v<AppVersion>`, `IVString1/v<AppVersion>` in `encryption.CryptoUtils`), so `ModelKeyStore` still matches.
- Debug image saving (`DebugImageSaver`, which writes to public storage under `FaceRD-Debug`) only runs when the AAR's own `BuildConfig.DEBUG` is true **and** `saveDebugImages=true` is passed. We never pass that extra, so it stays off.

### Resources (`R.txt` / `res/`)
- **Added:** `drawable/button_camera_flip` (xml), `id/frozen_preview`, strings `align_eyes_level`, `face_auth_title`, `hold_phone_steady`, `hold_phone_still`, `hold_phone_straight`, `hold_phone_upright`, `hold_phone_vertical`, `hold_phone_vertical_operator`, `keep_head_straight`, `keep_head_straight_operator`, `liveness_failed_retry`, `multiple_faces_detected`, `verifying_face`.
- **Removed:** `drawable/baseline_flip_camera_ios_24`, `drawable/camera_flip`, `id/tv_aua_details`.
- **Moved:** `drawable-v24/ic_launcher_foreground.xml` → `drawable-anydpi-v24/`.
- **Assets:** `faceliveness_v4.0.0.txt` → `faceliveness_v5.0.0.txt`.
- No resource the AAR references is missing; every `@type/name` in its `res/` exists in its own `R.txt`.

### Build errors hit and fixes
1. **`:app:checkDebugAarMetadata` failed:** *"Dependency 'com.uidai:facerd:1.0.1' requires libraries and applications that depend on it to compile against version 37 or later of the Android APIs. :app is currently compiled against android-36."*
   **Fix:** `compileSdk = 37` in `app/build.gradle.kts` and `capture/build.gradle.kts` (the android-37.0 platform is installed). `targetSdk` stays 36, so runtime behaviour doesn't change.
2. **Runtime class missing (the build passed, so this only showed up in my check):** I compared every class the AAR references with the debug APK's dex. One was missing: `androidx.camera.camera2.interop.Camera2CameraInfo$Companion`. `FaceAuthPreviewActivity.putCameraData`, on the capture-success path, calls `Camera2CameraInfo.Companion.from(...)` and reads the `cameraId` field. Both exist only in newer, Kotlin-based CameraX, not in 1.4.2. That would have thrown `NoClassDefFoundError` after every successful capture.
   **Fix:** `cameraCore = "1.6.1"` in `gradle/libs.versions.toml`. A shim isn't possible, because this is an androidx class. After the change, every class the AAR references is in the APK, and all 56 CameraX method/field references resolve against CameraX 1.6.1. The finger capture also uses CameraX, so it should be checked on a device.
3. **Resource override (no error, but wrong UI):** our shim `capture/src/main/res/drawable/button_camera_flip.png` would have overridden the AAR's new `button_camera_flip.xml`. **Fix:** deleted the png.

No missing-class or missing-resource errors needed new shims or `:facerd-compat` changes. The existing shims (`AadhaarComposablesUtility.kt`, `utility/theme/AadhaarColors.kt`, `:facerd-compat`) are now unused. They are still in the tree and can be removed in a follow-up.

## 4. Staging OTP

**Where it's set:** `capture/src/debug/java/app/gov/uidai/face/config/StagingOtp.kt`:
```kotlin
internal object StagingOtp {
    val CODE: String? = "123456"
}
```
The release source set has its own copy, `capture/src/release/java/app/gov/uidai/face/config/StagingOtp.kt`, with `val CODE: String? = null`.

**Exact condition** (`capture/src/main/java/app/gov/uidai/face/config/FaceConfig.kt`):
```kotlin
val stagingOtp: String?
    get() = StagingOtp.CODE.takeIf { BuildConfig.DEBUG && URI(baseUrl).host == STAGING_HOST }
// STAGING_HOST = "pehchaanstage.uidai.gov.in"
```
So the code is non-null only when **(a)** the variant's `StagingOtp.CODE` is non-null, **(b)** `app.gov.uidai.capture.BuildConfig.DEBUG` is true, and **(c)** the gateway base URL host is exactly `pehchaanstage.uidai.gov.in` (`FaceConfig(staging = true)`).

**How it's used:** `FaceRegistrationViewModel.sendOtp()`: once DEVICEVERIFY succeeds, the state becomes `AwaitingOtp(txnId)` and `config.stagingOtp?.let(::onOtpReceived)` submits DEVICEREGISTRATION. In `DashboardRoute`, `if (!viewModel.autoSubmitsOtp) otpConsent.start()` skips SMS User Consent only in that case. Otherwise the SMS path is unchanged.

**Why a release build can't reach it:**
1. **Not compiled in:** release builds compile `src/release/.../StagingOtp.kt`, where `CODE` is `null`. The `"123456"` literal exists only in the debug source set, so it isn't in the release APK at all. This doesn't depend on R8, which is disabled in this project.
2. **Runtime gate:** even if the constant were present, `BuildConfig.DEBUG` is `false` in release, so `takeIf` returns `null`.
3. **Host gate:** production (`operatormitra.uidai.gov.in`) never matches `STAGING_HOST`; `FaceConfigTest.stagingOtp_neverForProduction` covers this.

Verified: `:capture:compileReleaseKotlin` passes with the release copy.

## 5. Build and tests

| Command | Result |
|---|---|
| `./gradlew :app:assembleDebug` | **PASS** (fails on `checkDebugAarMetadata` without the compileSdk 37 fix) |
| `./gradlew :capture:testDebugUnitTest` | **PASS: 11 tests, 0 failures, 0 errors, 0 skipped** |
| `./gradlew :capture:compileReleaseKotlin` | **PASS** (release `StagingOtp` source set) |

Unit test breakdown: `GatewayCryptoTest` 8/8, `FaceConfigTest` 2/2 (new), `ExampleUnitTest` 1/1. `:app` and `:facerd-compat` have no unit tests. The project has no release unit-test variant.

APK checks (debug): `assets/faceliveness_v5.0.0.txt` is stored uncompressed (6,092,612 bytes, `noCompress += "txt"`), and every class the AAR references is in the dex.

Not done: no run on a device (face capture or finger capture with CameraX 1.6.1), and no release APK with R8 enabled.

## 6. Commit message

```
Face capture: faceRdModule 1.0.1 (liveness v5), AppVersionName extra, debug staging auto-OTP; compileSdk 37 + CameraX 1.6.1 for the new AAR
```

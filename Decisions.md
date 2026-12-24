# Decisions

## 2026-12-24 — Participant flow after face auth; captures linked by participant_id

**Decision:** after face auth the operator gives the resident a **participant ID**,
saved on the CLF backend with the face-auth reference ID
(`POST /clf/v1/participants {participant_id, reference_id}`), and every finger
capture from then on carries `participant_id`. Returning residents skip face auth:
the Dashboard's "Returning participant" looks the ID up
(`GET /clf/v1/participants/{participant_id}`) and goes straight to finger capture.
Details: `docs/participant_flow_report.md`.

**PID auth in debug is faked.** `DebugFakePidAuthRepository` (in `src/debug`, so it
is not compiled into release) returns `DEBUG-REF-<txnId>` after a real SDK capture.
Release binds `NotConfiguredPidAuthRepository`. The binding moved out of
`FaceBindingModule` into a per-build-type `PidAuthBindingModule`
(`src/debug` / `src/release`). It gets replaced by the real UIDAI auth API.
`capture` now also runs unit tests for release (AGP 9 only enables debug by
default), so `src/testRelease` can check that the fake isn't in the release classpath.

**The reference ID lives in memory only.** It is held by `ParticipantFlowViewModel`,
scoped to the nested nav graph `participant_graph` (FaceAuth → ParticipantId).
It never goes in a route argument, `SavedStateHandle`, preferences, Room or logs.
It is sent once in the POST, then dropped. It is also dropped when the graph is popped
(back, or on to capture). After process death it is gone, and the screen asks for face auth again.
The POST bypasses the debug HTTP logger and Chucker (`SensitiveRequests`), because
Chucker would otherwise store the body in its database. `ParticipantRepositoryImpl`
doesn't use `ResponseHandler`, which logs exceptions. `CreateParticipantRequest.toString()`
is redacted.

**Captures:** `CaptureRequest.participantId` is sent as `participant_id` (single) /
`participant_id_<i>` (batch), only when set. Legacy resident captures send exactly
what they did before. `pending_captures` gains `participantId` (DB v7, a real
`MIGRATION_6_7`, so queued captures survive the upgrade). The upload queue
groups by (resident, participant), so one batch never mixes two people. The resident
fields (`resident_pseudonym_id`, `ResidentInput` refId/dob/gender, the UID-entry
route) are left in place and are candidates for removal.

**Why:** UIDAI's reference ID ties a participant to one Aadhaar authentication without
the app keeping any Aadhaar data. The participant ID is the operator-facing handle that
later sessions and captures use.

## 2026-12-22 — Real FaceAuth SDK 1.2.4 wired in; AUA approval signed in the app (temporary)

**Decision:** `com.uidai.faceauth:face-auth-sdk:1.2.4` (GitHub Packages
`UIDAITechCenter/FaceRdOfflineAuthSDK`, credentials `GITHUB_USER` /
`GITHUB_TOKEN` from local.properties) is now bound behind `FaceAuthSdk` via
`UidaiFaceAuthSdk`, which replaces `UnavailableFaceAuthSdk` (deleted). Where the
PDF guide (v3) differs from UIDAI's sample repo (`docs/` + `MainActivity.kt`),
we follow the sample and the SDK's actual classes. The differences are in
`docs/faceauth_sdk_wiring_report.md`.

**The AUA private key is in the app, temporarily, for both build types.**
This goes against UIDAI's guidance ("the private key must never be inside the
mobile app"). `LocalAuaApprovalRepository` ports the sample's `signJson` /
`verifyDeviceSignature` / `signJsonPayload` / `sha256Base64` and signs the
registration approval on the phone with `FACE_AUA_PRIVATE_KEY_STAGING`
(debug) or `FACE_AUA_PRIVATE_KEY_PROD` (release), read from local.properties.
Today both hold the sample's staging key (AUA code `uidai_face_sdk_stg_l1`).
**The key must move to the UIDAI AUA service before release.** Swapping it
is one `@Binds` in `FaceBindingModule`: bind an API-backed
`AuaApprovalRepository` (`NotConfiguredAuaApprovalRepository` is kept as the
placeholder) and delete `LocalAuaApprovalRepository`.

**Why:** the UIDAI approval API does not exist yet, and without an approval
the SDK cannot register a device, so no part of the flow can run. Signing
locally unblocks registration, `init()` and capture now, behind the same
interface the server call will use.

**Shape:**
- `face/config/FaceAuthEnvironmentConfig` is the only reader of the
  `FACE_AUA_*` BuildConfig fields. Debug uses `Environment.STAGING` plus the
  _STAGING pair; release uses `Environment.PROD` plus the _PROD pair. Gradle
  fills only the pair for the variant's build type (the other pair is `""`), so
  a release APK never carries the staging key and vice versa. A missing value is
  `""`, which means `AuaKeyNotConfigured`.
- `FaceAuthSdk` now mirrors the real API: `state()` (NOT_REGISTERED / READY),
  `prefetch()` (called from `Application.onCreate`), `initiateRegistration()`
  (payload as JSON), `completeRegistration(signedJson)`, `clearRegistration()`,
  `init(onProgress)`, `capturePid(activity, uid, txnId): PidBlock(xml, json)`.
- PID-only capture: `AuthParams(skipFaceMatching = true, generatePid = true,
  returnCapturedImage = false, txnId, uid, language = "en")`, reference image
  `""`. No `generatePidBlock()`: in this mode the SDK builds the PID itself
  and `onReady` never fires (checked in the SDK bytecode). The sample's
  `onReady { generatePidBlock() }` never runs.
- SDK errors map by code, following the sample's `docs/4-error-codes.md`
  (`FaceAuthErrorMapper`). **410 → `RegistrationExpired`**: `FaceAuthUseCase`
  runs a forced device setup (`clearRegistration()`, register, `init`) once
  and retries capture once. The PDF-only error names (TOKEN_EXPIRED,
  PID_ENCRYPTION_FAILED, ATTESTATION_FAILED, ...) don't exist in the SDK and
  are gone.
- Device signature check fails → `DeviceSignatureInvalid`, and nothing is
  signed (the sample only logs it and signs anyway). The SDK generates the
  device key as RSA and always sends `algo: "RS256"`, so the sample's
  SHA256withRSA check holds. Decoded AUA key bytes are zeroed after use.
- `PidAuthRepository.authenticate(uid, PidBlock, txnId)` is still
  NotConfigured. `FaceAuthResult.referenceId` is the code from UIDAI's AuthRes,
  returned by the AUA service.

**Data rules (unchanged, extended):** the UID, PID (xml/json), registration
payload, approval, signatures and key are never logged. None of the sample's
logging was ported. `PidBlock` and `FaceAuthEnvironmentConfig` override
`toString()` to leave out the PID and the key.

**Verified:** `:app:assembleDebug`, `:capture:compileReleaseKotlin`, and
`:capture:testDebugUnitTest` (37 tests, 0 failures: 36 face tests, including
new signer and error-mapper tests). Kotlin stayed at 2.2.10: it reads the
SDK's 2.3.21 metadata, and the SDK pulls `kotlin-stdlib` up to 2.3.21 at
runtime. **Coding and build only: not run on a device.**

---
## 2026-12-21 — UIDAI FaceAuth SDK replaces the Mitra face path (behind our own interface)

**Decision:** Resident face auth moves from Mitra's path (OTP-based
DEVICEVERIFY / DEVICEREGISTRATION, the faceRdModule capture AAR, and our own
align → embed → PID → TOKENUPGRADE pipeline) to the UIDAI FaceAuth SDK
(`com.uidai.faceauth:face-auth-sdk:1.2.0`; reference: *FaceAuth SDK
Integration Guide v3*, kept outside the repo). The flow is now: one-time
device registration (SDK payload → AUA approval → SDK), `init()`, then
PID-only capture (`skipFaceMatching = true`, `generatePid = true`). The PID
block goes unchanged to a PID-auth API, which returns a reference ID.

**Why:**
- **No mobile number or SIM.** Mitra registers the device by sending an OTP
  to the resident's mobile and reading it from SMS. Our devices are held by
  operators, and they authenticate many residents. There is no resident SIM
  on the device, and an operator's phone number is not the resident's. The
  SDK registers the *device* with UIDAI through the AUA backend, with no
  mobile or OTP anywhere.
- **Operator-held device.** Registration is per device installation, not per
  resident. After that, each resident needs only their Aadhaar number and a
  live face capture.
- **Less to own.** The SDK does liveness, capture, PID building and
  encryption, and holds the device keys in the TEE. The OpenCV wrapper and
  `.so` files (~29 MB), the encrypted embedding model (24 MB), the capture
  AAR and its shims, and the expired-certificate PID encryption we inherited
  from Mitra all go.

**Shape:** `face/sdk/FaceAuthSdk` is our own interface that mirrors the
guide's API as suspend functions. `UnavailableFaceAuthSdk`, which throws
`FaceAuthError.SdkUnavailable`, is bound until the artifact is available. It
will then be replaced by a `UidaiFaceAuthSdk` adapter (planned calls are in
`docs/faceauth_sdk_integration_report.md`). Until then, the GitHub Packages
repository and the dependency are deliberately not in the build.
`AuaApprovalRepository` and `PidAuthRepository` are contracts with
NotConfigured implementations that return typed errors.
`DeviceSetupUseCase` registers only when the SDK reports NOT_REGISTERED, or
when forced. `FaceAuthUseCase` re-registers once and retries once on
TOKEN_EXPIRED or PID_ENCRYPTION_FAILED, as the guide recommends. The UI is
`FaceAuthScreen`, reached from the Dashboard entry "Face auth (resident)".

**Data rules:** the UID, PID, image, tokens and approval are never logged,
persisted or cached. The Aadhaar number lives only in the screen's
composition (`remember`, not `rememberSaveable`), is masked, and is cleared
on success. `FaceAuthLog` can only take a state, an error code and a txnId,
and logs only in debug builds. The PID string goes to `PidAuthRepository`
unchanged, and a unit test checks this.

**Parked, not deleted: the Mitra gateway layer** (`GatewayCaller`,
`FaceGatewayApi`, `GatewayAction`, `GatewayHeaderInterceptor`,
`GatewayRequestFactory`, `GatewayModels`, `GatewayCrypto`, `EnvelopeCipher`,
`GatewayCerts`, `GatewayKeyStore`, `DeviceIdProvider`,
`PlayIntegrityProvider`, `FaceSecureStore`, `FaceGatewayModule`, the protobuf
definitions, `GatewayCryptoTest`). It still compiles but nothing calls it.
The PID-submission API is not known yet, and if it turns out to be a Mitra
gateway action, this envelope, pinning and header code is what it needs.
Delete it once that API is settled. `FaceConfig` keeps only what this layer
uses.

**Removed:** the OTP registration flow, faceRdModule AAR, `:facerd-compat`
and shims, OpenCV, the embedding model, our PID pipeline, TOKENUPGRADE, the
`local-repo` Maven repository, `play-services-auth-api-phone`, ML Kit face
detection and Guava (both only for the AAR), the `FaceAuthPreviewActivity`
override, `:app` `noCompress "txt"` (no other `.txt` assets), and the
`FACE_TEST_MOBILE` / `FACE_MODEL_KEY` / `FACE_MODEL_IV` BuildConfig fields.
TFLite stays (fingerprint capture). `FACE_TEST_UID` stays but is now unused.

**Pending inputs (blocking a working flow):**
1. **The SDK artifact**, or GitHub Packages credentials for
   `UIDAITechCenter/FaceRdOfflineAuthSDK` (user and a PAT with `read:packages`).
   The guide also lists a SAST/DAST security audit report as a prerequisite
   for the integration key.
2. **The AUA code / Sub-AUA code** that `init()` and the registration payload
   (`dpId`) need, with our AUA public key registered with UIDAI.
3. **The AUA approval API**, which checks and signs the SDK's registration
   payload (device code, device signature, app certificate hash).
4. **The PID-auth API**: request shape, where the UID goes, and which field
   is the reference ID that `FaceAuthResult.referenceId` should carry.

**Verified:** `:app:assembleDebug`, `:capture:testDebugUnitTest` (21 tests,
0 failures) and `:capture:compileReleaseKotlin` pass. **Coding only: not run
on a device. The SDK path cannot run at all until the artifact is in.**

---

## 2026-12-18 — Part 3: face auth / TOKENUPGRADE (align → embed → PID → TOKENUPGRADE)

**Decision:** Port Mitra's onboarding TOKENUPGRADE (reference:
Mitra `docs/tokenupgrade_report.md`). `FaceAuthUseCase.authenticate(uid, Captured)`
runs: liveness check → `FaceLandmarks.parse(keyJson)` → `FaceAligner`
(ArcFace 5-point template ×300/112, `estimateAffinePartial2D`, `warpAffine`
300×300) → `FaceEmbedder` (112×112 RGB NHWC, `(x/255−0.5)/0.5`,
original + flipped averaged, L2-normalised, 512 floats) → `PidBuilder`
(report §6, one timestamp for FaceData / IV / AAD / 19-byte data prefix /
hmac) → `FaceAuthRepository.tokenUpgrade` (Bearer L0 `sessionToken`,
`isMinor=false`; stores `sessionTokenL1` / `refreshTokenL1`, clears them on
error). The Dashboard calls it after Face Capture succeeds with
`FACE_TEST_UID` (debug only) and logs only status / error code / requestId
(tag `FaceAuth`).

**Dependencies:** OpenCV = Mitra's `openCVLibrary343-releaseInternal.aar`
(Java wrapper only) served as `com.uidai:opencv:3.4.3` from `local-repo`,
plus Mitra's `libopencv_java3.so` (arm64-v8a 64 KB-aligned, armeabi-v7a) in
`capture/src/main/jniLibs`; ~29 MB of native code. TFLite stays 2.17.0
(same as Mitra). `embedding_model_v002.txt` (24,348,752 bytes, AES-GCM)
copied into `capture/src/main/assets`; it is decrypted in memory with the
key/IV from `ModelKeyStore` (the same DEVICEREGISTRATION key the liveness
model uses). All copies are byte-identical to Mitra's; Mitra was only read.

**Expired FaceRD certificates (Mitra report F1):** the PID session key is
encrypted under Mitra's ACTIVE certs, both expired: staging
`OU=AuthStaging25082025` (notAfter 2025-08-25, `ci=20250825`) and prod
e-Mudhra (notAfter 2025-09-23, `ci=20250923`). Our `GatewayCerts.PID_STAGING`
/ `PID_PROD` are byte-identical to them (SHA-256 checked). Neither we nor
Mitra check `notAfter`. Mitra has newer certs only as commented-out lines
(staging `AuthStaging11082030`, prod UIDAI 2028); we did not switch, to keep
parity with what the server currently accepts from Mitra. **Ask backend which
cert / `ci` they decrypt with**; prod stays a TODO in `GatewayCerts`.

**Deviations from Mitra (fail fast instead of silent bad data):** model load
is a suspend `init()` the caller awaits (F3); missing keys, decrypt failure,
unreadable asset, TFLite rejection, NaN or all-zero output, missing OpenCV
or an empty affine transform are typed `FaceAuthException`s; no OpenCV
Manager fallback; no LensHub gate; no analytics; the PID, embedding, UID and
tokens are never logged, and the debug Chucker / `FaceGwHttp` loggers now
redact `Authorization`. `pidOptions` is built directly instead of via
Jackson XML; `PidBuilderTest` pins it to a golden string produced by
Mitra's own classes (Jackson 2.15.2 + Gson 2.10.1). Details in
`docs/part3_tokenupgrade_report.md`.

**Verified:** `:app:assembleDebug`, `test` (23 tests, 0 failures) and
`:capture:compileReleaseKotlin` pass; the APK contains both `.so` files and
the model (stored). **Not run on a device or against staging yet.**

---

## 2026-12-18 — Compose BOM 2025.08.00 (Compose runtime 1.9.0) for faceRdModule 1.0.1

**Decision:** `composeBom` `2024.12.01` → `2025.08.00` in
`gradle/libs.versions.toml`. faceRdModule 1.0.1 calls
`Composer.shouldExecute(ZI)Z` (5 call sites), which exists only in Compose
runtime 1.9.0; on 1.7.8 it crashed with `NoSuchMethodError`. BOM 2025.08.00
pins runtime / ui / foundation / animation / material to 1.9.0 and material3
to 1.3.2 (checked against its POM on Google Maven).

**Not changed:** Kotlin 2.2.10, `activityCompose` 1.9.3, `material3` 1.3.2,
navigation-compose 2.9.6, `lifecycleViewmodelCompose` 2.9.1. Their POMs ask
for Compose runtime 1.0.1–1.7.8, so the BOM's 1.9.0 wins without bumping them.

**Verified:** every `compose.runtime:runtime:` line in `:app:dependencies`
resolves to 1.9.0; the debug APK's dex has `Composer.shouldExecute(ZI)Z`;
`:app:assembleDebug` passes with no Compose API errors;
`:capture:testDebugUnitTest` 11/11 passes. Not run on a device yet. Details
in `docs/compose_bump_report.md`.

---

## 2026-12-18 — faceRdModule AAR 1.0.1 (liveness v5), AppVersionName, staging auto-OTP

**Decision:** `local-repo/com/uidai/facerd/1.0.1/facerd-1.0.1.aar` is
Mitra's `faceRdModule-v1-design-final.aar` (`assets/faceliveness_v5.0.0.txt`,
replacing v4.0.0); 1.0.0 is deleted and `:capture` depends on
`com.uidai:facerd:1.0.1@aar`. A minimal `.pom` sits beside it (1.0.0 had
none; `metadataSources { artifact() }` ignores it). `FaceCaptureContract`
also passes `AppVersionName` (new `Constants.APP_VERSION_NAME`) with the
same `FaceConfig.MODEL_APP_VERSION`; the model key aliases
(`SecretKey1/<flavor>/v<AppVersion>`, `IVString1/v<AppVersion>`) are
unchanged in the new bytecode, so `ModelKeyStore` still matches.

**The new AAR needed:**
- `compileSdk` 37 in `:app` and `:capture` (its `aar-metadata.properties`
  has `minCompileSdk=37`; `checkDebugAarMetadata` fails on 36). `targetSdk`
  stays 36.
- CameraX 1.4.2 → 1.6.1 (`cameraCore` in libs.versions.toml; also used by
  the finger capture). `putCameraData` (capture success path) calls
  `Camera2CameraInfo.Companion.from(...)` and reads the `cameraId` field,
  which only exist since camera-camera2 moved to Kotlin; on 1.4.2 the build
  passes but the result crashes with `NoClassDefFoundError`. All 56 CameraX
  member refs in the AAR resolve against 1.6.1, and every class it references
  is in the debug APK's dex.
- `capture/src/main/res/drawable/button_camera_flip.png` removed: the AAR now
  ships `button_camera_flip.xml`, and our png would have overridden it.

**Now unused, kept:** the new AAR no longer references
`AadhaarComposablesUtilityKt`, `in.gov.uidai.pehchaan.utility.R` or
`utility.theme.AadhaarColors` (checked with javap), so
`AadhaarComposablesUtility.kt`, `utility/theme/AadhaarColors.kt` and
`:facerd-compat` can be removed in a follow-up (that also drops the
"publish `:facerd-compat` with `:capture`" requirement).

**Staging auto-OTP:** `FaceConfig.stagingOtp` is non-null only when
`BuildConfig.DEBUG` and the base URL host is `pehchaanstage.uidai.gov.in`.
The value comes from `StagingOtp` in `capture/src/debug` ("123456"); the
`capture/src/release` copy is `null`, so the constant is not in release
builds. `FaceRegistrationViewModel` submits it right after DEVICEVERIFY
returns the txnId, and `DashboardRoute` skips `otpConsent.start()` when
`autoSubmitsOtp`. Production and release keep SMS User Consent unchanged.

**Verified:** `:app:assembleDebug`, `:capture:testDebugUnitTest` (11 tests,
incl. new `FaceConfigTest`) and `:capture:compileReleaseKotlin` pass;
`faceliveness_v5.0.0.txt` is stored uncompressed in the APK. Not run on a
device. The AAR's debug image saving needs its own `BuildConfig.DEBUG` plus a
`saveDebugImages` extra we do not pass, so it stays off.

---

## 2026-12-17 — DEBUG-only network inspection on the face gateway (staging diagnosis)

**Decision:** Debug builds add Chucker and `HttpLoggingInterceptor` (BODY,
tag `FaceGwHttp`) to the face gateway OkHttp client, after
`GatewayHeaderInterceptor` so the X-* and Authorization headers show.
`FaceAuthRepositoryImpl` logs (tag `FaceGwPlain`) each request protobuf
before sending, the decrypted response protobuf (logged inside the parse
lambda), `ApiResult.Error` message / code / `GatewayError`, and whether the
Play Integrity token was REAL or DUMMY. `GatewayCaller` logs the action, the
crypto timestamp and the raw error body. To log the timestamp,
`GatewayRequestFactory.encrypted` takes an optional `cryptoTs`, which defaults
to the same `GatewayCrypto.cryptoTimestamp()`, so the request bytes are
built the same way.

**Why:** The gateway body is encrypted, so Chucker alone can't show what
DEVICEVERIFY / DEVICEREGISTRATION send and get back on staging.

**Warning:** These logs and the Chucker DB contain UID, mobile, OTP, the
Bearer SUT / session tokens and the model key / IV in plaintext. Every one is
behind `BuildConfig.DEBUG`, and release uses `chucker library-no-op`. Before
merge they **must be removed or kept DEBUG-only**.

**Verified:** `./gradlew :capture:compileDebugKotlin :app:assembleDebug
:app:assembleRelease` passes. The release APK has no `FaceGwPlain` /
`FaceGwHttp` strings and no Chucker classes; the debug APK has both.

---

## 2026-12-17 — Face auth API moved to the repo's Clean MVVM layout

**Decision:** `app.gov.uidai.face` now follows the registration pattern:
`data/remote/api/FaceGatewayApi` (was `network/GatewayApi`),
`data/remote/GatewayCaller` (was `network/GatewayClient`, now returns the
repo's `ApiResult`), `data/remote/network/*` (action, models, header
interceptor, request factory, `DeviceIdProvider`, moved unchanged),
`data/remote/PlayIntegrityProvider` (moved from `session/`),
`repository/FaceAuthRepository` + `impl/FaceAuthRepositoryImpl` (logic moved
from `session/FaceSessionRepository`), `usecase/FaceRegistrationUseCase` +
`impl/FaceRegistrationUseCaseImpl`, domain models `model/OtpSession` and
`model/FaceRegistration` (protobuf types stay inside the repository), and
`ui/FaceRegistrationViewModel` + `ui/SmsOtpConsent` (Compose version of the
SMS User Consent reader: same API, regex and `SmsRetriever.SEND_PERMISSION`).
Bindings are in a new `face/di/FaceBindingModule` (`@Binds @Singleton`),
because `registration/di/UseCaseModule` is a `@Provides` object and both
registration modules only bind registration classes; `FaceGatewayModule`
providers renamed to `provideX`. Gateway failures map to
`ApiResult.Error(message = gateway message or exception message, code = HTTP
status, errorData = GatewayError)`; `GatewayError` gained a `@Transient
requestId` (our X-Request-ID; Gson ignores it when parsing).
`FaceCaptureContract` now returns `Failed(19800, "SDK init failed: …")` and
clears the image when 19800 comes with the AAR's `occurred_exception` extra
(its `sendResultInException`, checked with `javap`).

**Why:** One pattern across the SDK, ViewModel-driven UI, and no protobuf or
gateway types above the repository.

**Changed on purpose:** `deviceRegistration` takes `otpTxnId` as a parameter
(the ViewModel keeps it in `AwaitingOtp`) instead of the repository storing
it. Calling `deviceVerify` / `deviceRegistration` before `nonce()` now
returns `ApiResult.Error` instead of throwing. Input is validated in the use
case (12-digit UID, 10-digit mobile, 4–6 digit OTP).
`EnvelopeCipher` and `GatewayCryptoTest` only had the `PayloadMetadata`
import path changed.

**Removed:** `GatewayResult`, `session/FaceSessionRepository`,
`session/SmsOtpConsentReader`, the TEMP NONCE / registration smoke test in
`RegistrationActivity`. **Added:** a "Face Register (debug)" button under
"Face Capture" on the Dashboard Overview tab, only when `BuildConfig.DEBUG`,
using `FACE_TEST_UID` / `FACE_TEST_MOBILE`; it starts SMS consent before
`sendOtp` and logs / toasts only lengths, flags, HTTP code and requestId
(`FaceReg`). **Kept:** request builders, headers, crypto
(`GatewayCrypto` / `EnvelopeCipher` / `PidCipher` / `EmbeddingEncoder` /
`GatewayKeyStore`), integrity-token caching and dummy fallback, deviceSSK,
FCM fallback, what is written to `FaceSecureStore` and `ModelKeyStore`.

**Verified:** `./gradlew :capture:compileDebugKotlin :capture:testDebugUnitTest
:app:assembleDebug` passes without `-x` (GatewayCryptoTest 8/8). Not run on
a device yet.

---

## 2026-12-17 — Face capture: Mitra's prebuilt faceRdModule AAR behind a Dashboard button (capture only)

**Decision:** Mitra's `faceRdModule-v-design-final.aar` is served as a
local Maven artifact (`local-repo/com/uidai/facerd/1.0.0/facerd-1.0.0.aar`,
`implementation("com.uidai:facerd:1.0.0@aar")`); `:capture` is a published
library, so a plain `files(".aar")` dependency is not allowed.
`app.gov.uidai.face.capture.FaceCaptureContract` launches
`com.uidai.facedetection.FaceAuthPreviewActivity` with the same extras as
Mitra's `beginCapture()` (AppVersion = `FaceConfig.MODEL_APP_VERSION`
"1.0.0", Flavor = `FaceConfig.flavor`, Mitra's defaults for camera / AUA /
FlowType) and maps 19800 / 100 / 101 / 102 / other to
`Captured` / `Back` / `Backgrounded` / `Timeout` / `Failed`. The image is
read from the AAR's own prefs (`keyFullImage`, CIPHER then PLAIN) and
cleared in both modes before launch and after reading (Mitra never clears
it). `FaceCaptureWindowGuard` adds FLAG_SECURE to the capture Activity.
`ModelKeyStore` writes the liveness-model key/IV under the exact aliases
the AAR's `CryptoUtils` reads (`shared_preferences_secrets`,
`SecretKey1/<flavor>/v1.0.0`, `IVString1/v1.0.0`; checked in the AAR
bytecode and Mitra's utility `CryptoUtils`). `deviceRegistration` saves
there on success; debug builds can seed it from `FACE_MODEL_KEY` /
`FACE_MODEL_IV` in local.properties. A "Face Capture" button on the
Dashboard Overview tab asks for CAMERA, launches capture and logs only
sizes / flags (`FaceCap`).

**AAR runtime deps on Mitra code:** the AAR was compiled against Mitra's
`:utility` and calls classes that are not in the AAR. Without them the
build passes but `FaceAuthPreviewActivity` crashes on open. Added minimal
copies of what it touches: root-package `AadhaarComposablesUtility.kt`
(`AadhaarBack`, `PillStepper`; Mitra ships the same shim),
`in.gov.uidai.pehchaan.utility.theme.AadhaarColors` (`AadhaarRed`,
`SuccessGreen`), `in.gov.uidai.pehchaan.utility.R.color.BackgroundPrimary`
(#FFEBEBEB, Mitra's value), and `drawable/button_camera_flip.png` (the AAR
layout references it but does not contain it).

**`utility.R` comes from the `:facerd-compat` module, not a source shim:**
the first version had a hand-written `in/gov/uidai/pehchaan/utility/R.kt`
in `:capture`. AGP strips `R.class` / `R$*.class` from library modules'
classes, so it never reached the APK and `GraphicOverlay.createWindowFrame`
threw `NoClassDefFoundError: in/gov/uidai/pehchaan/utility/R$color` when
`FaceAuthPreviewActivity` opened. Replaced it the way Mitra does it: a
resource-only library `:facerd-compat` (namespace
`in.gov.uidai.pehchaan.utility`, only `res/values/colors.xml` with
`BackgroundPrimary`), so AGP generates the real `R$color` in the app.
`javap` on the AAR's classes.jar shows `R$color.BackgroundPrimary` is the
only `utility.R` field it reads. `:capture` depends on it with
`implementation(project(":facerd-compat"))`, so **`:facerd-compat` must be
published together with `:capture` when the SDK is released** (it is not
set up for `maven-publish` yet); otherwise SDK consumers hit the same crash. `:app` sets `noCompress += "txt"` because the AAR opens
`faceliveness_v4.0.0.txt` with `openFd` (Mitra does the same).

**Why:** Get the official capture screen running in our SDK before
building PID / embedding on top of it.

**Removed:** nothing. **Kept:** fingerprint flow untouched; no OpenCV
(the capture AAR does not use it); no Chucker / body logging on face
code; existing CameraX 1.4.2 / Lottie 6.6.7 / TFLite 2.17.0 /
security-crypto 1.1.0 (Mitra: CameraX 1.3.0 in :registration, Lottie
6.6.3, LiteRT 1.4.0, security-crypto 1.1.0-alpha03). Added ML Kit
face-detection 16.1.7 (Mitra's) and Guava 33.4.0-android.

**Verified:** `:capture:compileDebugKotlin :app:assembleDebug` pass with
`-x :capture:installDebugPythonRequirements` (chaquo.com pip mirror was
unreachable that day, unrelated to this change; the step reused its
previous output). Debug APK checked: merged manifest has
`FaceAuthPreviewActivity` exported="false", `faceliveness_v4.0.0.txt` is
stored uncompressed, the shim classes, AAR, ML Kit and Guava are in the
dex. After the `:facerd-compat` change `:app:assembleDebug` passes with and
without the `-x`, and dexdump on the debug APK shows
`in.gov.uidai.pehchaan.utility.R$color` (static int `BackgroundPrimary`),
`theme.AadhaarColors` and `AadhaarComposablesUtilityKt` (`AadhaarBack`,
`PillStepper`). Not run on a device yet; release build (R8 on) not checked; no
`FACE_MODEL_KEY` / `FACE_MODEL_IV` in local.properties yet.

---

## 2026-10-22 — Capture flow: one Activity, capture loop owns the sequence and the upload

**Decision:** Removed the Intent/ActivityResult hop into `CaptureActivity`.
`RegistrationActivity`'s single NavHost now has a `Routes.CaptureLoop`
destination (`CaptureLoopRoute`) that renders `CameraScreen` /
`SlapCaptureRoute` directly. `RegistrationViewModel` (already Activity-scoped
and shared by `CaptureMethodRoute` / `RegistrationRoute`) is the session
ViewModel: `startSlapSequence` / `startHandSequence` (ordering logic
unchanged) fill the queue, `activeCapture` exposes the current position,
and the capture screens hand back a `CaptureResult` holding the final
`Bitmap` in memory through `onCaptureResult`. On success the ViewModel marks
the finger `UPLOADING`, launches JP2 encode -> (single finger only)
`FingerEmbedder.embed` -> `EncryptionService.encryptImage` ->
`CaptureQueueManager.uploadOrQueue` in an `@ApplicationScope`
`CoroutineScope(SupervisorJob() + Dispatchers.Default)` (new
`CoroutineScopeModule`), and starts the next capture at the same moment.
When the queue empties, or on back-press / abort / capture failure /
camera-permission denial, `activeCapture` goes null and the loop pops back
to the screen that launched it, with statuses intact.

**Screen reuse:** `CameraController` is single-use (`closeCamera()` stops its
threads), so each run of same-type captures (a "segment": single-finger vs
slap) gets a fresh controller (`Provider<CameraController>`) and a
`hiltViewModel(key = ...)` instance. Within a segment the screen stays
mounted: `captureId` changes trigger `viewModel.reset()` + `restartCapture()`
(single finger) or `viewModel.reset()` (slap). Left -> right slap is handled
in place by making `SlapCaptureListener.expectedHandType` mutable.

**Why:** Each finger previously went back to the method screen and
relaunched an Activity, paying for camera + model start-up and passing
images through PidOptions XML and a base64 file in `cacheDir/shared`
behind a FileProvider. Uploads ran in `viewModelScope`.

**Removed:** `CaptureActivity`, `CaptureRoutes`, `PidOptions` / `Opts` /
`CustOpts` / `Param` / `SDKResponse`, `XmlMapper`, `JourneyConstant`,
`SDK_*` + `CAPTURE_TIMEOUT` result codes, `FingerSDKManager(Impl)`,
`SlapCaptureLauncher`, `SDKResult`, Jackson XML / kotlin / stax deps, the
shared FileProvider + `file_path.xml`, `CameraFragment`, `GuidelineFragment`,
`GuidelineAdapter`, `DebugSettingsFragment`, `sdk_nav_graph.xml` and the
`activity_camera` / `fragment_camera` / `fragment_guideline` layouts. Chaquopy
start-up and the debug `MainThreadWatchdog` moved into `RegistrationActivity`,
which also asks for `WRITE_EXTERNAL_STORAGE` below Q (as CaptureActivity did).
`CameraController.closeCamera()` now tolerates a session that never opened.

**Kept:** `FingerEmbedder` -- still used by `SharedViewModel` (initialize /
embed on assets) and for single-finger captures (the grid preview and
`registerUser`). The bound impl is still `DemoFingerEmbedderImpl`. The
BuildConfig.DEBUG gating for review screens / segmentation / local saves is
unchanged.

**Verified:** `:app:assembleDebug` and `:app:assembleRelease` pass. Not yet
tested on a device.

**Follow-up needed:** On-device pass of both sequences. Legacy view classes
now appear unreferenced (`BottomSheetView`, `LiveQualityScoresView`,
`OverlayMaskView`, `BottomCameraControllerView`, `ChipExtensions`,
`list_item_guideline.xml`) -- left for a separate cleanup.

---

## 2026-10-22 — Collapse to one library module (:capture) + :app shell

**Decision:** Folded `:network`, `:utility`, `:core` and `:registration` into
`:capture` (in that order, building after each). Kotlin packages are
unchanged (`in.gov.uidai.network`, `in.gov.uidai.utility`,
`app.gov.uidai.registration`, `in.gov.uidai.embedding` now live under
`capture/src/main/java`). `settings.gradle.kts` is `include(":app",
":capture")` and `:app` depends only on `:capture`. One namespace
(`app.gov.uidai.capture`): every registration `R` / `BuildConfig` import
now points at capture's.

**Core:** `CoreActivity` / `CaptureSDK` deleted. Callers used
`CaptureActivity.createIntent` directly and `parseResponse` accepted the
`CAPTURE_*` codes (both later removed by the flow change above).

**Registration merge:** manifest entries (INTERNET, POST_NOTIFICATIONS,
`RegistrationActivity`), Room / WorkManager / Hilt-work, Retrofit / OkHttp,
JP2, Coil, Chucker debug / no-op release, the compose foundation 1.7.6
force and Remote Config moved into `capture/build.gradle.kts`.
`BACKEND_URL` now comes from `local.properties` per build type
(`BACKEND_URL_DEBUG` / `BACKEND_URL_RELEASE`) through
`androidComponents.onVariants` with a lazy provider: only the variant
being built needs its key, and a missing key fails with "Missing
BACKEND_URL_<TYPE> in local.properties ...".

**Resource collisions:** dropped registration's `app_name` (`:app`'s value
already won at runtime, so the JP2 gallery folder is unchanged),
`hello_blank_fragment`, `md_theme_surface` (same colour), and the
identical fonts, launcher icons/drawables and backup XMLs (`:app` already
overrides them). Registration's strings, `black` / `white` and
`Theme.ContactlessRegistration` were appended to capture's values.

**Dedup:** one `PreferenceStore` / `PreferenceType` (union: BOOLEAN, INT,
FLOAT, DOUBLE, STRING, CHOICE) writing to `debug_settings`. Registration's
old `attendance_app_pref` file is copied in once (keys not already present)
and cleared, so stored operator / resident values survive the update. One
`FileRepository` (`in.gov.uidai.network.data.local`) with the bitmap-save
and JP2-save / readAsset methods and a single `StorageModule` binding. One
`toYYYYMMDDHHmmss` (utility).

**Verified:** `:app:assembleDebug` + `:app:assembleRelease` pass. Fail-fast
checked by removing `BACKEND_URL_DEBUG` locally.

---

## 2026-09-03 — Slap capture v3: native MediaPipe Tasks HandLandmarker (replaces Python/Chaquopy bridge)

**Decision:** Replaced the Python/Chaquopy `mediapipe` bridge for slap-capture
hand detection with Google's native MediaPipe Tasks Android library
(`com.google.mediapipe:tasks-vision`), which this project already depends on
and already uses natively in `MediapipeSegmenter.kt`. Added
`SlapHandLandmarker.kt` (mirrors `MediapipeSegmenter.kt`'s
`BaseOptions`/`RunningMode.IMAGE`/`Delegate.CPU` setup pattern, but wraps
`HandLandmarker` instead of `ImageSegmenter`), rewired
`SlapFrameAnalyzer.analyze()`'s internals to call it (public signature
unchanged, so `SlapCaptureListener`/`SlapCaptureViewModel`/`SlapCaptureRoute`
needed zero changes), and fully reverted the `slap_frame_check` Python
function + its `PyObject` extension helpers back to pristine (this repo's
`liveness_detector_mediapipe.py`/`PyObjectExt.kt` are back to their
pre-slap-work state — the file was never a real dependency, since Python
`mediapipe` was never actually declared in the Chaquopy `pip {}` block and
isn't reliably installable there at all, being a heavy native/Bazel-built
package).

**Model asset:** Downloaded from
`https://storage.googleapis.com/mediapipe-models/hand_landmarker/hand_landmarker/float16/latest/hand_landmarker.task`
(the exact URL given in the task, confirmed live/working) to
`capture/src/main/assets/hand_landmarker.task` (7.8MB, verified as a valid
zip-based `.task` bundle containing `hand_detector.tflite` +
`hand_landmarks_detector.tflite`). Re-download from that same URL if the
asset is ever lost — it always resolves to Google's latest float16 build.

**Why:** `ModuleNotFoundError: No module named mediapipe` crashed the
slap-capture screen on entry every time, because the pip-installed
`mediapipe` package was never actually wired into Chaquopy's `pip {}` block
and Python `mediapipe` is not a lightweight pure-Python package Chaquopy
can reliably build for Android regardless. The native Tasks Vision library
is Google's officially supported Android path for this exact model family
and was already a proven, working dependency in this codebase.

**No handedness mirroring correction applied:** `CameraSettings.CAMERA_FACING`
defaults to `LENS_FACING_BACK` (see `CameraController.kt`), and back-camera
frames aren't mirrored, so `HandLandmarker`'s handedness label is used as-is
-- same assumption the earlier Python `HandDetector` made.

**Affects:** `capture/src/main/assets/hand_landmarker.task` (new),
`capture/.../domain/method/hand/SlapHandLandmarker.kt` (new),
`capture/.../usecase/slap/SlapFrameAnalyzer.kt` (internals rewritten, public
API unchanged), `capture/src/main/python/liveness_detector_mediapipe.py`
(reverted to pristine -- no slap code), `capture/.../utils/extension/PyObjectExt.kt`
(reverted to pristine). `capture/build.gradle` already had
`implementation libs.tasks.vision` wired in from the original
`MediapipeSegmenter.kt` work -- no dependency changes needed.

**Verified:** `:capture:compileDebugKotlin` passes. Built `:app:assembleDebug`,
installed on a connected device, and launched the flow directly via
`in.gov.uidai.core.CoreActivity` (bypassing the registration UI) with a
`fingerType=Left` PidOptions request -- confirmed via `adb logcat` that
`hand_landmarker.task` loads successfully, `HandLandmarker.detect()` runs
cleanly every throttled frame (~130-240ms per call on-device, no crash, no
exception), and a screenshot confirms `SlapCaptureRoute` renders correctly
("Left hand · 4-finger slap" label, "Move hand closer" status, dark bottom
bar) with no crash on entry.

**Follow-up needed:** None for correctness. Real inference latency
(~130-240ms/call on the test device) is well above the ~10fps/100ms
throttle target, meaning actual effective detection cadence is closer to
~4-7fps in practice -- the `isProcessing` guard in `SlapCaptureListener`
already self-limits to whatever the real inference speed allows, so this
doesn't break anything, but the "~10fps" framing in the earlier Decisions
entry is now aspirational-ceiling rather than actual-achieved on this
device.

---

## 2026-09-03 — Slap capture v2: simple standalone detector + screen (replaces earlier complex plan)

**Decision:** Rebuilt slap capture (Left/Right, 4-finger) as a small, standalone
`SlapCaptureListener` (`ImageReader.OnImageAvailableListener`) plugged directly
into `CameraController.setOnImageAvailableListener()`, instead of the earlier
`ImageProcessor` subclass / `HandCheckRunner` design from the previous session.
No guide-overlay silhouette, no Stage1/Stage2 pipeline, no dual fast/slow
check runners. Used the defaults given in this task's spec unchanged:
**2 consecutive passing frames** for the auto-capture debounce, **~10fps
(100ms) throttle** for the Python bridge calls, **area ratio threshold
0.65**, and **8% crop padding**.

**Why:** Explicit instruction to keep this lean — the earlier design's
`ImageProcessor` base-class hooks (`includesFingerCheck`, `extraStage1*`,
etc.) added real surface area to a shared file for a single new capture
mode. This version touches no shared pipeline file at all: `CameraController`
is reused completely unmodified (its `setOnImageAvailableListener` was
already decoupled from `ImageProcessor` for exactly this kind of use), and
`SlapCaptureListener`/`SlapFrameAnalyzer`/`SlapCaptureViewModel` are all new,
self-contained files.

**Affects:** `capture/.../usecase/slap/SlapFrameAnalyzer.kt`,
`capture/.../usecase/slap/SlapCaptureListener.kt`,
`capture/.../ui/camera/slap/SlapCaptureViewModel.kt`,
`capture/.../ui/camera/slap/SlapCaptureRoute.kt`,
`capture/src/main/python/liveness_detector_mediapipe.py` (`slap_frame_check`).

**Follow-up needed:** None functionally required, but the 0.65/2-frame/10fps
values are still untuned against real device footage — same recalibration
caveat as before, just simpler knobs now (all four constants live as
`private const val`s at the top of `SlapCaptureListener`, not
preference-store-backed this time, since nothing else in this design reads
`PreferenceStore` for slap-specific values).

---

**Decision:** `SlapCaptureViewModel` constructor-injects its own
`CameraController` (via plain `@Inject constructor`, since `CameraController`
isn't `@Singleton`-scoped) rather than receiving one from `CaptureActivity`
the way `CameraScreen.kt` does. The ViewModel is responsible for
`initializeCamera()`/`closeCamera()`/listener wiring itself; `SlapCaptureRoute`
only calls methods on `viewModel.cameraController`.

**Why:** The task explicitly asked for "a CameraController instance (same
construction pattern CameraViewModel uses)" -- `CameraViewModel` doesn't
actually hold one today (it's Activity-owned there), so the closest faithful
reading was "get it via plain Hilt constructor injection," which naturally
gives the ViewModel-owned shape the spec described, and keeps
`CaptureActivity`/`CameraScreen.kt` completely untouched for the existing
single-finger flow (per the explicit constraint not to touch either).

**Affects:** `capture/.../ui/camera/slap/SlapCaptureViewModel.kt`.

**Follow-up needed:** None -- `CameraController`'s own camera-open/close
lifecycle already guards against double-init (`isCameraInitialized` flag).

---

**Decision:** `slap_frame_check()` (Python) does NOT rotate the frame or
compensate for sensor orientation -- it runs MediaPipe Hands directly on the
raw NV21→BGR frame, exactly mirroring the spec's literal function signature
(no rotation parameter) and `process_frame()`'s existing (also
non-rotating) conversion. Rotation is instead handled entirely on the
Kotlin side: `SlapCaptureListener` rotates the returned fingertip/box points
from raw sensor space to upright-image space using a new `PointF.rotateACW()`
extension (mirroring the existing `RectF.rotateACW()` in the same file,
same per-point transform), before publishing them to `SlapLiveState` --
the crop itself needs no rotation compensation since `CameraFrame.getByteArray()`
crops the raw NV21 bytes directly in their native (already-consistent) space,
and the final saved bitmap gets rotated upright via the existing
`Bitmap.rotate()` extension, same as everywhere else in this codebase.

**Why:** Keeps the Python function exactly as simple as specified. The
rotation math genuinely has to live somewhere for the on-screen fingertip
markers to land in the right place, and reusing `RectF.rotateACW()`'s proven
per-corner transform (rather than inventing a new one) was the lowest-risk
option available without device testing.

**Affects:** `capture/.../utils/extension/RectFExtensions.kt`
(`PointF.rotateACW()`, `RectF.inflatedByPercent()` -- both additive),
`capture/.../usecase/slap/SlapCaptureListener.kt`.

**Follow-up needed:** Verify on a real portrait device that fingertip
markers land under the actual fingertips, particularly at sensor rotations
90/270 (most phones). This is the one part of this design not exercised by
any existing, already-verified code path.

---

**Decision:** Confirming **Thumbs (2-finger, dual-hand) capture remains out
of scope** -- not built in this session either. The registration module's
"Choose capture method" screen's Thumbs chip stays selectable (per the
original task) but does not enable Continue (`isMethodReadyToContinue` only
treats `LEFT_SLAP`/`RIGHT_SLAP` as ready); `SlapCaptureLauncher.toExpectedHandType()`
throws `IllegalArgumentException` for `SlapSubOption.THUMBS` as a defensive
guard, since that code path should be unreachable given the Continue-button gate.

**Affects:** `registration/.../ui/registration/method/CaptureMethodRoute.kt`,
`registration/.../usecase/SlapCaptureLauncher.kt`.

**Follow-up needed:** Build Thumbs capture as a separate task when
prioritized -- different detection shape entirely (2 hands simultaneously,
thumb-only landmarks).

# FaceAuth SDK integration report

Date: 2026-12-21 · Branch: `feature/faceauth_sdk` (from `feature/face_auth` at `ff713a9`) · Reference: *UIDAI FaceAuth SDK Integration Guide v3* (`FaceAuth_SDK_Integration_Guide_v3.docx.pdf`, 37 pages, read in full; it stays outside the repo).

**Redactions:** this report contains no UID, PID, image, token, key or approval. It cites the guide by section and API name only.

| Commit | Summary |
|---|---|
| `d8df607` | refactor(face): remove Mitra OTP registration, capture AAR and own PID pipeline |
| `041cfb3` | feat(face): FaceAuth SDK flow behind an interface (device setup, PID-only capture) |

Nothing was pushed. The SDK dependency and the GitHub Packages repository are **not** in the build.

## 1. Commit 1: removals (`d8df607`, 54 files, +20 / −2065)

### Deleted
| Area | Files |
|---|---|
| OTP registration | `FaceRegistrationUseCase`, `FaceRegistrationUseCaseImpl`, `FaceRegistrationViewModel`, `SmsOtpConsent`, `OtpSession`, `FaceRegistration`, `StagingOtp` (debug + release), `FaceConfigTest` |
| Capture AAR glue | `FaceCaptureContract`, `ModelKeyStore`, `AadhaarComposablesUtility.kt`, `in/gov/uidai/pehchaan/utility/theme/AadhaarColors.kt`, the `:facerd-compat` module (4 files) |
| Own PID pipeline | `FaceAligner`, `FaceEmbedder`, `FaceLandmarks`, `OpenCvLoader`, `PidBuilder`, `PidModels`, `PidCipher`, `EmbeddingEncoder`, `PidBuilderTest`, `EmbeddingEncoderTest` |
| TOKENUPGRADE | `FaceAuthUseCase` + `FaceAuthUseCaseImpl`, `FaceAuthResult`, `FaceAuthError` (old `FaceAuthException`), **`FaceAuthRepository` + `FaceAuthRepositoryImpl`** (see §6), `FaceBindingModule` (recreated in commit 2) |
| Binaries | `jniLibs/{arm64-v8a,armeabi-v7a}/libopencv_java3.so`, `assets/embedding_model_v002.txt`, `local-repo/com/uidai/facerd/1.0.1/*`, `local-repo/com/uidai/opencv/3.4.3/*` |

### Modified
| File | Change |
|---|---|
| `settings.gradle.kts` | Drop `:facerd-compat` and the `local-repo` Maven repository, which is now empty. |
| `capture/build.gradle.kts` | Drop `com.uidai:facerd`, `:facerd-compat`, `com.uidai:opencv`, `play-services-auth-api-phone`, ML Kit face detection, Guava. BuildConfig loop keeps only `FACE_TEST_UID`. TFLite stays. |
| `gradle/libs.versions.toml` | Remove the matching versions and library aliases. |
| `app/build.gradle.kts` | Remove `noCompress += "txt"`. The only `.txt` assets were the AAR's liveness model and the embedding model. |
| `capture/src/main/AndroidManifest.xml` | Remove the `FaceAuthPreviewActivity` `exported` override. |
| `face/config/FaceConfig.kt` | Keep only what the parked gateway uses (`baseUrl`, `cloudProjectNumber`, `STAGING_HOST`, `X_VERSION`). |
| `face/di/FaceGatewayModule.kt` | Remove the `PidCipher` provider. |
| `face/data/remote/GatewayCaller.kt` | KDoc: "Parked (unused) until the PID-submission API is known." |
| `face/capture/FaceCaptureWindowGuard.kt` | Was: lifecycle callback adding FLAG_SECURE to the AAR's activity. Now: `secure(window)` returns a release function. |
| `registration/ui/dashboard/{DashboardRoute,DashboardViewModel,screens/OverviewTab}.kt` | Remove the Face Capture / Face Register buttons, the launcher, the permission and SMS consent wiring, and the ViewModel's `prepareFaceCapture` / `authenticateFace` and their injections. |
| `test/.../GatewayCryptoTest.kt` | Remove `pidCiIsCertExpiry` and `embeddingLength`, which tested deleted classes. The 6 gateway tests remain. |

### Parked (compiles, unused)
`GatewayCaller`, `FaceGatewayApi`, `GatewayAction`, `GatewayHeaderInterceptor`, `GatewayRequestFactory`, `GatewayModels`, `GatewayCrypto`, `EnvelopeCipher`, `GatewayCerts` (its `PID_*` constants are now unreferenced), `GatewayKeyStore`, `DeviceIdProvider`, `PlayIntegrityProvider`, `FaceSecureStore`, `FaceGatewayModule`, the protobuf definitions, `GatewayCryptoTest`. Nothing injects `GatewayCaller`.

## 2. Commit 2: the SDK flow (`041cfb3`)

All paths are under `capture/src/main/java/app/gov/uidai/face/` unless noted.

| File | What |
|---|---|
| `sdk/FaceAuthSdk.kt` | Interface: `state()`, `initiateRegistration(): String`, `completeRegistration(approval)`, `init()`, `capturePid(txnId): String`; `SdkState { NOT_REGISTERED, REGISTERED }`. |
| `sdk/UnavailableFaceAuthSdk.kt` | Bound implementation; every call throws `FaceAuthError.SdkUnavailable`. KDoc names the `UidaiFaceAuthSdk` replacement. |
| `model/FaceAuthError.kt` | Sealed `Exception` with loggable `code` and `retryable`, plus `toApiError()` / `ApiResult.Error.faceAuthError()` helpers. |
| `model/FaceAuthResult.kt` | `FaceAuthResult(referenceId: String)`. |
| `repository/AuaApprovalRepository.kt`, `repository/impl/NotConfiguredAuaApprovalRepository.kt` | `approve(payload): ApiResult<String>` → `APPROVAL_API_NOT_CONFIGURED`. |
| `repository/PidAuthRepository.kt`, `repository/impl/NotConfiguredPidAuthRepository.kt` | `authenticate(uid, pid, txnId): ApiResult<FaceAuthResult>` → `PID_AUTH_API_NOT_CONFIGURED`. |
| `usecase/DeviceSetupUseCase.kt`, `usecase/impl/DeviceSetupUseCaseImpl.kt` | `ensureReady(forceRegistration = false)`: if NOT_REGISTERED or forced, initiate → approve → complete, then `init()`. A mutex serialises it. |
| `usecase/FaceAuthUseCase.kt`, `usecase/impl/FaceAuthUseCaseImpl.kt` | `authenticate(uid, onStep)`: 12-digit check → `ensureReady()` → `capturePid(UUID)` → `PidAuthRepository.authenticate`. TOKEN_EXPIRED / PID_ENCRYPTION_FAILED → `ensureReady(forceRegistration = true)` once, then one retry with a new txnId. |
| `log/FaceAuthLog.kt` | `log(state, code, txnId)` is the only logging API. Logcat tag `FaceAuth`, debug builds only. |
| `di/FaceBindingModule.kt` | Hilt `@Binds @Singleton` for all of the above. |
| `ui/FaceAuthViewModel.kt` | `FaceAuthUiState`: Idle, SettingUpDevice, Capturing, Authenticating, Success(referenceId), Error(code, retryable). Also `setUpDeviceAgain()` and `onCameraPermissionDenied()`. |
| `ui/FaceAuthScreen.kt` | Masked Aadhaar field (digits 1–8 masked, `NumberPassword`, plain `remember`, cleared on success), runtime CAMERA permission, Start / Retry / "Set up device again" / Continue, FLAG_SECURE through `FaceCaptureWindowGuard`. |
| `registration/utils/Routes.kt` | `Routes.FaceAuth` (no arguments, so the UID never goes in a route). |
| `registration/RegistrationActivity.kt` | NavHost destination. `onAuthenticated` has the TODO for the participant ID screen and navigates up for now. |
| `registration/ui/dashboard/{DashboardRoute,screens/OverviewTab}.kt` | "Face auth (resident)" button on the Overview tab. |
| `capture/src/test/.../face/usecase/{FaceAuthFakes,FaceAuthUseCaseImplTest,DeviceSetupUseCaseImplTest}.kt` | Fakes and 14 tests (§4). |

## 3. Planned `UidaiFaceAuthSdk` adapter calls (per the guide)

The adapter wraps each callback API in `suspendCancellableCoroutine`, calls the SDK on the main thread, and throws only `FaceAuthError`. It must not log `result.message`, payloads, approvals or PID data. The guide's own samples log `$error - $message`; the adapter does not.

| Our call | SDK call (guide section) | Result handling |
|---|---|---|
| `state()` | `FaceAuthSDK.getState(context)` (§3.1) | `SDKState.NOT_REGISTERED` → `NOT_REGISTERED`; any other value → `REGISTERED`, matching the guide's sample, which only branches on NOT_REGISTERED. |
| `initiateRegistration()` | `FaceAuthSDK.initiateDeviceRegistration(context, <AUA/Sub-AUA code>) { result -> }` (§3.1; the sample passes `"DEMO"`) | `SDKResult.Success` → `result.data as RegistrationRequestPayload`, serialised to the string the AUA approval API accepts. `SDKResult.Error` → `FaceAuthError.Other(code)`. |
| `completeRegistration(approval)` | `FaceAuthSDK.completeDeviceRegistration(context, approvalResponse) { comp -> }` (§3.1, step 4) | `SDKResult.Success` → return. `SDKResult.Error` → `Other(code)`. `approvalResponse` is the AUA-signed approval, passed unchanged. |
| `init()` | `FaceAuthSDK.init(context = applicationContext, packageId = <our applicationId>, onReady = { }, onError = { error -> })` (§3.2) | `onReady` → return. `onError` → map as below. Remember readiness for the process so repeat calls are cheap; the guide says once per app session. |
| `capturePid(txnId)` | `FaceAuthSDK.startAuthentication(activity, "", AuthParams(generatePid = true, skipFaceMatching = true, txnId = txnId), callback)` (§3.4, PID-only flow; table in §8) | `onPIDReady(pidData)` → return `pidData` **as is**. `onFailure(error, errorCode, message)` → map. `onCancelled()` → `Cancelled`. `onReady()` → `FaceAuthSDK.generatePidBlock()` if the SDK needs it (§3.3 sample; the §3.4 sample leaves it a no-op). Ignore `onSuccess` and `onCaptureProgress` (progress could feed the UI later). `returnCapturedImage` stays false (the §3.4 sample sets true): we never need the image. |

### AuthError → `FaceAuthError`
| SDK | Ours |
|---|---|
| `LIVENESS_FAILED` | `LivenessFailed` |
| `CAMERA_PERMISSION` (code 915) | `CameraPermission` |
| `SDK_NOT_INITIALISED` | `SdkNotInitialised` |
| `TOKEN_EXPIRED` | `TokenExpired` → use case re-registers once and retries |
| `ATTESTATION_FAILED` | `AttestationFailed` (not retryable) |
| `DEVICE_NOT_SUPPORTED` | `DeviceNotSupported` (not retryable) |
| `PID_ENCRYPTION_FAILED` | `PidEncryptionFailed` → use case re-registers once and retries |
| `CAMERA_ERROR` | `CameraError` |
| `onCancelled()`, codes 731 / 973 (user abort) | `Cancelled` |
| `FACE_NOT_MATCHED` (not expected with `skipFaceMatching = true`), anything else | `Other(errorCode)` → code `SDK_ERROR_<n>` (guide Appendix A) |

## 4. Build and test results

| Command | Result |
|---|---|
| `./gradlew :app:assembleDebug :capture:testDebugUnitTest :app:testDebugUnitTest` after commit 1 | BUILD SUCCESSFUL; 7 tests, 0 failures (`GatewayCryptoTest` 6, `ExampleUnitTest` 1). `:app` has no unit tests (NO-SOURCE). |
| The same, after commit 2 | BUILD SUCCESSFUL; **21 tests, 0 failures**: `FaceAuthUseCaseImplTest` 9, `DeviceSetupUseCaseImplTest` 5, `GatewayCryptoTest` 6, `ExampleUnitTest` 1. Hilt graph validated by `:app:assembleDebug`. |
| `./gradlew :capture:compileReleaseKotlin` after commit 2 | Success. |
| Debug APK contents after commit 1 | No `libopencv_java3.so`, embedding model or liveness model. |

The tests cover:
- **FaceAuthUseCase:** invalid UID (5 shapes; the SDK and backend are never touched); not registered → setup runs before capture, with step order; TOKEN_EXPIRED → exactly one re-registration and one retry with a new txnId; PID_ENCRYPTION_FAILED is handled the same way; TOKEN_EXPIRED twice → gives up after one retry; LIVENESS_FAILED is not retried; PID passed through unchanged (`assertSame`, with whitespace / CRLF / unicode, and the same txnId as the capture); backend error typed as `BACKEND_502`; log lines never contain the UID or PID.
- **DeviceSetupUseCase:** registered → only `state` and `init`, no approval call; not registered → initiate → approve(payload) → complete(approval) → init; approval failure stops before complete; forced registration; logs never contain the payload or approval.

**Not done:** no device testing (coding only), and the SDK path cannot execute until the artifact is in.

## 5. Guide inconsistencies to confirm with UIDAI

1. **Versions:** the cover says v1.2.0 (1 May 2026), the property table says Version 1.1 (3 Sept 2026) and SDK 1.1.117, and the dependency line says `1.2.0`.
2. **`onPIDReady` type:** `PidResult` in §3.3, `String` ("full encrypted PID JSON blob") in §3.4. We need the exact string to forward unchanged.
3. **`startAuthentication` signature:** 3 arguments `(context, params, callback)` in the "5.3" sample, 4 arguments `(context, "", params, callback)` in §3.4. Also, whether `AuthParams.pidOptions` (wadh etc.) is required for our AUA.
4. **AUA code in `init()`:** §1 says AUA_CODE / SUB_AUA are required for `SDK.init()`, but the documented signature only has `context` and `packageId`.
5. **`registerDevice()`** appears in §3.2 and the error table, but the API is `initiate…` / `completeDeviceRegistration`. Can it be called when the state is already REGISTERED, for TOKEN_EXPIRED recovery?
6. **Registration payload and approval format:** the guide shows both XML and JSON for every message, and `RegistrationRequestPayload` is a typed object. Which serialisation does the AUA approval API take, and which does `completeDeviceRegistration` expect?
7. **Device key algorithm:** Ed25519 / secp384r1 (§1, PID section) versus ECDSA P-256 (§3.1 key spec) versus `SHA256withRSA` / `RS256` labels in the samples. The AUA backend needs the right one to verify the device signature.
8. **Error codes:** 880 and 881 each appear twice with different meanings, and 9707's message reads "9708".

## 6. Deviations from the task and judgment calls

- **`FaceAuthRepository` + `FaceAuthRepositoryImpl` deleted** (not on any list). They were the Mitra NONCE / DEVICEVERIFY / DEVICEREGISTRATION / TOKENUPGRADE consumer of the gateway, and they could not compile without `ModelKeyStore`, `OtpSession`, `FaceRegistration` and the old `FaceAuthResult`. The gateway itself stays parked.
- **Guava removed** as well as ML Kit. Both were added only as runtime dependencies of the AAR (commit `e30ae30`), and nothing imports them.
- **The `local-repo` Maven block** was removed from `settings.gradle.kts`, because the directory is empty after the deletions.
- **`FaceConfig` trimmed**, and two `GatewayCryptoTest` cases for deleted classes were removed.
- **`FaceCaptureWindowGuard` API changed** from `install(app)` (keyed on the AAR activity) to `secure(window)`, because the new screen is Compose inside the single activity.
- **Interface extensions:** `ensureReady(forceRegistration: Boolean = false)`, because TOKEN_EXPIRED needs re-registration while the SDK still reports REGISTERED, and `authenticate(uid, onStep = {})` so the UI can show SettingUpDevice / Capturing / Authenticating.
- **Extra `FaceAuthError` cases** besides the SDK list: `InvalidUid`, `ApprovalApiNotConfigured`, `PidAuthApiNotConfigured`, `Backend(httpCode)`.
- **`FaceAuthLog`** logs in debug builds only, per guide §1.1.2 ("Logging is stripped from release builds").
- **`FACE_TEST_UID`** BuildConfig field kept, as it was not on the removal list, but nothing uses it any more.
- **Docs** (`Decisions.md`, this report) are left uncommitted for review.

## 7. Open items

1. **Pending inputs:** the SDK artifact or GitHub Packages credentials; the AUA / Sub-AUA code; the AUA approval API; the PID-auth API and which field is the reference ID. See `Decisions.md`.
2. **Activity for capture:** `startAuthentication` takes an Activity, but `capturePid(txnId)` has none. The adapter needs a foreground-activity holder (lifecycle callbacks); otherwise the interface has to change to take one.
3. **Participant ID navigation:** the TODO in `RegistrationActivity`; Success currently navigates back.
4. **Guide §1.1 security controls** are required before UIDAI issues an integration key and are not part of this change. They include root / debugger / hook / emulator detection, APK signature pinning, a tapjacking filter (`FLAG_WINDOW_IS_OBSCURED`), screen-recording detection, `network_security_config` with SPKI pinning, `allowBackup=false`, and shrinking / obfuscation (`:capture` release has `isMinifyEnabled = false`).
5. **Delete the parked gateway** once the PID-submission API is known, if it isn't a Mitra gateway action.
6. **Optional:** a Verhoeff checksum check on the UID (currently 12 digits only, as specified).
7. **Device testing:** none was done.

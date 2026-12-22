# FaceAuth SDK wiring report

Branch `feature/faceauth_sdk`, 2026-12-22. Follows on from
`docs/faceauth_sdk_integration_report.md` (the interface-only step).

**Status:** the real SDK (`com.uidai.faceauth:face-auth-sdk:1.2.4`) is bound.
`:app:assembleDebug`, `:capture:compileReleaseKotlin` and
`:capture:testDebugUnitTest` (37 tests, 0 failures) pass. **Coding and build
only: not run on a device.**

References (outside the repo, not copied in): *FaceAuth SDK Integration Guide
v3* (PDF), and UIDAI's sample repo `FaceRdOfflineAuthSDK` (`docs/1-prerequisites.md`,
`docs/3-api-guide.md`, `docs/4-error-codes.md`, `MainActivity.kt`). Where they
disagree, we follow the sample docs and code, checked against the SDK's own
classes (`javap` on the 1.2.4 AAR).

## Flow

```
Application.onCreate ── prefetch()                      (model / OpenCV downloads start)

FaceAuthScreen ─(activity, uid)─▶ FaceAuthUseCase
  DeviceSetupUseCase.ensureReady()
    state() == NOT_REGISTERED ?
      initiateRegistration() ──payload JSON──▶ AuaApprovalRepository.approve()
                                               (LocalAuaApprovalRepository: verify device sig, sign)
      completeRegistration(signed JSON) ◀──────┘
    init()                                      (once per process)
  capturePid(activity, uid, fresh txnId) ──▶ PidBlock(xml, json)
     └─ 410 RegistrationExpired → ensureReady(force: clearRegistration + register + init), retry once
  PidAuthRepository.authenticate(uid, pid, txnId)   (still NotConfigured)
```

## Changed files

**Build**
- `settings.gradle.kts`: GitHub Packages repo
  `https://maven.pkg.github.com/UIDAITechCenter/FaceRdOfflineAuthSDK`,
  credentials `GITHUB_USER` / `GITHUB_TOKEN` from local.properties (env vars as
  a fallback), limited to group `com.uidai.faceauth`.
- `capture/build.gradle.kts`: `implementation("com.uidai.faceauth:face-auth-sdk:1.2.4")`
  (transitively `facerd:1.0.18` and `opencv:3.4.3`). BuildConfig fields
  `FACE_AUA_CODE_STAGING`, `FACE_AUA_PRIVATE_KEY_STAGING`, `FACE_AUA_CODE_PROD`,
  `FACE_AUA_PRIVATE_KEY_PROD` from local.properties (`""` if missing). Only the
  build type's own pair is filled (debug → STAGING, release → PROD), and the other
  pair is `""`.
- `app/build.gradle.kts`: `androidResources.noCompress += ["tflite", "txt"]`,
  as in the sample. The SDK ships `face_embedding_model.tflite`, and `facerd`
  ships `faceliveness_v5.0.0.txt` (6 MB). Both are now `Stored` in the APK.

**New**
- `face/config/FaceAuthEnvironmentConfig.kt`: the only reader of the `FACE_AUA_*`
  fields. Exposes `sdkEnvironment`, `auaCode` and `auaPrivateKey`. Provided by
  `FaceBindingModule`.
- `face/sdk/UidaiFaceAuthSdk.kt`: the adapter over `FaceAuthSDK`
  (`suspendCancellableCoroutine`, resumed at most once).
- `face/sdk/RegistrationPayloadJson.kt`: the payload JSON codec shared by the
  adapter and the signer.
- `face/sdk/FaceAuthErrorMapper.kt`: SDK code / `AuthError` → `FaceAuthError`.
- `face/repository/impl/LocalAuaApprovalRepository.kt`: the temporary on-device
  AUA signer.
- Tests: `LocalAuaApprovalRepositoryTest` (9), `FaceAuthErrorMapperTest` (5).

**Changed**
- `face/sdk/FaceAuthSdk.kt`: the real API (`state`, `prefetch`,
  `initiateRegistration`, `completeRegistration`, `clearRegistration`,
  `init(onProgress)`, `capturePid(activity, uid, txnId)`). `SdkState` is
  `NOT_REGISTERED` / `READY`. `PidBlock(xml, json)` has a redacting `toString`.
- `face/model/FaceAuthError.kt`: the cases now follow the doc's code groups
  (`RegistrationExpired`, `NotRegistered`, `Cancelled`, `CameraPermission`,
  `CaptureFailed`, `DeviceNotAllowed`, `Network`, `SdkInitFailed`, `Integration`,
  `AlreadyRegistered`, `Other`) plus the AUA signer errors (`AuaKeyNotConfigured`,
  `DeviceSignatureInvalid`, `ApprovalSigningFailed`). Removed: the PDF-only names
  and `SdkUnavailable`.
- `face/model/FaceAuthResult.kt`: KDoc. `referenceId` is the code from UIDAI's
  AuthRes, returned by the AUA service.
- `face/repository/AuaApprovalRepository.kt` (`approve(payloadJson)`),
  `PidAuthRepository.kt` (`authenticate(uid, pid: PidBlock, txnId)`), and both
  NotConfigured implementations.
- `face/usecase/*`: `authenticate(activity, uid)`. A forced setup now calls
  `clearRegistration()` first. Re-registration and the retry trigger on 410.
- `face/di/FaceBindingModule.kt`: binds `UidaiFaceAuthSdk` and
  `LocalAuaApprovalRepository`, and provides `FaceAuthEnvironmentConfig`.
- `face/ui/FaceAuthViewModel.kt`, `FaceAuthScreen.kt`: the screen passes its
  Activity. The error texts are the doc's "Tell the user" lines.
- `ContactlessFingerSDKApplication.kt`: `faceAuthSdk.prefetch()` in `onCreate`.
- Tests: `FaceAuthFakes`, `FaceAuthUseCaseImplTest`, `DeviceSetupUseCaseImplTest`.

**Deleted:** `face/sdk/UnavailableFaceAuthSdk.kt`.

**Not committed:** `local.properties` (gitignored) now has `FACE_AUA_CODE_STAGING`
/ `_PROD` = `uidai_face_sdk_stg_l1` and `FACE_AUA_PRIVATE_KEY_STAGING` / `_PROD`
= the sample's AUA key (one line). `GITHUB_USER` / `GITHUB_TOKEN` were already
there.

## Guide (PDF) vs. sample docs / code / SDK

| Topic | PDF guide v3 | Sample + SDK 1.2.4 (what we did) |
|---|---|---|
| Version | `face-auth-sdk:1.2.0` | `1.2.4` |
| Repo credentials | `providers.gradleProperty("GITHUB_USER")` | read from `local.properties` in settings |
| Permissions | declare CAMERA/INTERNET, request CAMERA at runtime | the SDK declares them and asks for camera itself (915 if denied). We keep our runtime request: harmless, and the screen already had it |
| `getState()` | `SDKState.NOT_REGISTERED` / other | `NOT_REGISTERED` / `READY_FOR_FACE_AUTH` |
| `initiateDeviceRegistration` | `(ctx, "DEMO") { }` | `(ctx, auaCode, config) { SDKResult }`. `SDKResult.Error.code` is a **String** |
| `init` | `(context, packageId, onReady, onError = { error -> })` | `(context, packageId, serverCertificateBase64 = null, config, onReady, onError = { AuthError, Int, String? -> }, progressCallback)` |
| `startAuthentication` | `(activity, params, cb)` | `(activity, referenceImageBase64, params, cb)`. `""` for PID-only |
| PID-only `onReady` | call `generatePidBlock()` | not needed: with `generatePid = true` the SDK starts PID generation itself and `onReady` fires only for `generatePid = false` (SDK bytecode). The sample's `onReady { generatePidBlock() }` is dead code in this mode |
| `onPIDReady` | `(pidData: String)` / `PidData` | `(PidResult)` with `.xml` and `.json` |
| `AuthParams.uid` | not mentioned | present, and the sample passes it. We pass the resident's UID |
| Error enum | `TOKEN_EXPIRED`, `PID_ENCRYPTION_FAILED`, `FACE_NOT_MATCHED`, `ATTESTATION_FAILED`, `CAMERA_PERMISSION`, ... | none of these exist. Real `AuthError`: `USER_CANCELLED`, `CAMERA_PERMISSION_DENIED`, `LIVENESS_FAILED`, `SECURITY_CHECK_FAILED`, `NETWORK_ERROR`, ... We map **by code** (docs/4-error-codes.md) |
| Registration expiry | "TOKEN_EXPIRED → registerDevice() again" | **410** → `clearRegistration()`, register again |
| Device key | EC P-256 / Ed25519 | registration generates **RSA** (`KeyAlgorithmType.RSA`), with EC/Ed25519 fallbacks. Signature `algo` is always `"RS256"` |
| Approval JSON (PDF p.15) | `approval` without `appCertHash` | the sample's `RegistrationApprovalBlock` includes `appCertHash`. We port the sample |
| Environment | — | the sample uses `PRE_PROD`. We use `STAGING` (debug) / `PROD` (release), as instructed |
| AUA key in app | sample code signs in-app | docs: "never inside the mobile app". We do it temporarily (see Decisions.md) |

## Kotlin

**No bump.** The SDK is built with Kotlin 2.3.21, but Kotlin 2.2.10 reads its
metadata (the compiler accepts metadata one minor version ahead), and every
build and test passed. Kotlin, KSP and the Compose compiler are unchanged
(2.2.10 / 2.2.10-2.0.2). Note: the SDK's POM pulls `kotlin-stdlib` (and
`kotlin-parcelize-runtime`) up to **2.3.21** on the runtime classpath. That is
fine for 2.2-compiled code, but if anything misbehaves, bump the plugin to 2.3.x
rather than forcing the stdlib down.

## Open items

1. **Move AUA signing to the UIDAI service before release.** Then rebind
   `AuaApprovalRepository` and delete `LocalAuaApprovalRepository` and the
   `FACE_AUA_PRIVATE_KEY_*` fields. Release builds currently carry the key in
   BuildConfig (R8 does not hide string constants).
2. **PROD values are the staging values.** `FACE_AUA_CODE_PROD` /
   `FACE_AUA_PRIVATE_KEY_PROD` hold the sample's staging AUA code and key, while
   release uses `Environment.PROD`. Release registration will fail until a real
   prod AUA code is issued and our app's package name and signing-cert hash are
   registered with UIDAI (9736 / 9737). Debug and release certs differ.
3. **PID-auth API** (`PidAuthRepository`) is still NotConfigured, so the flow
   ends in `PID_AUTH_API_NOT_CONFIGURED` after a successful capture. Open:
   whether it takes the xml or the json PID, and the AuthRes field for
   `referenceId`.
4. **Device checks.** The SDK rejects USB debugging (892), developer options
   (911), emulators and rooted phones. Device testing needs a phone with these
   off, so it can't be done from an `adb` debug session.
5. **Device-key fallback.** If key generation falls back from RSA to EC/Ed25519,
   the sample's check (driven by `algo = "RS256"`) fails and we stop with
   `DeviceSignatureInvalid` instead of signing. Watch for this on devices
   without RSA keystore support.
6. **Packaging.** The sample sets `packaging.jniLibs.useLegacyPackaging = true`.
   Not added here, because the SDK's own `.so` files load via `System.loadLibrary`,
   and OpenCV / the model are downloaded at runtime. Revisit if native loading
   fails on device. `libc++_shared.so` comes from both the SDK and our CMake
   build, and the build picked one without complaint. Check that it is compatible on device.
7. **`init()` progress** is plumbed (`onProgress`) but not shown in the UI yet.
   First-run model download can take a while.
8. **Security audit.** The guide lists a SAST/DAST report and runtime controls
   (FLAG_SECURE: done; `allowBackup=false`, network security config, etc.) as
   prerequisites for the integration key. Not reviewed in this change.
9. The sample's `faceauth_api_curl.txt`, keystore, signing passwords and
   local.properties were not copied into the repo.

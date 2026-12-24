# Participant flow after face auth: report

Branch `feature/faceauth_sdk`, 2026-12-24. Build: `:app:assembleDebug` OK. Unit tests:
`:capture:testDebugUnitTest` 62/62 and `:capture:testReleaseUnitTest` 62/62 pass.

## 1. Screens

| Screen | File | What it does |
|---|---|---|
| Dashboard (Overview tab) | `ui/dashboard/screens/OverviewTab.kt` | The face-auth button is relabelled **"New participant (face auth)"**. A new **"Returning participant"** button is added below it. |
| Face auth | `face/ui/FaceAuthScreen.kt` (unchanged) | On `FaceAuthUiState.Success`, "Continue" hands the reference ID to the graph's ViewModel and opens Participant ID. |
| Participant ID (new) | `ui/participant/ParticipantIdScreen.kt` → `ParticipantIdRoute` | The operator types the ID (1–64 chars, `[A-Za-z0-9_-]`, surrounding spaces trimmed). Save stays disabled until the ID is valid, and an inline hint shows the allowed format. **Save** sends the POST. A 409 shows *"This participant ID already exists"* under the field; editing clears it so they can try another ID. On success: current participant → finger capture. Back (top bar or system back) leaves the whole flow. If the reference is missing (process death), the screen shows "Face authentication is no longer available…" and an **Authenticate again** button. |
| Returning participant (new) | same file → `ReturningParticipantRoute` | Same field and validation. **Continue** sends the GET. A 404 shows *"Participant not found"*. On 200: current participant → finger capture, with no face auth. |
| Finger capture | `NewCaptureMethodRoute` + `CaptureLoopRoute` (unchanged) | Reused as is, under a new `participant_capture` route that skips the resident lookup. |

ViewModels are in `ui/participant/ParticipantViewModels.kt`:
- `ParticipantIdViewModel` (abstract) holds the input, validation, submit and error-message handling.
- `ParticipantFlowViewModel` adds the reference ID and `save()`.
- `ReturningParticipantViewModel` adds `find()`.

## 2. Navigation

```
Dashboard ──"New participant"──▶ participant_graph (nested graph)
                                   ├─ face_auth          (start)
                                   └─ participant_id
                                        │ Save → 201
                                        ▼  popUpTo(participant_graph, inclusive)
Dashboard ──"Returning participant"──▶ returning_participant
                                        │ GET → 200
                                        ▼  popUpTo(returning_participant, inclusive)
                                   participant_capture ──▶ capture_loop (existing)
```

- `participant_graph` scopes `ParticipantFlowViewModel` (`hiltViewModel(graphBackStackEntry)`), so `face_auth` and `participant_id` share it. Popping the graph clears it. That happens on back from Participant ID and on the way to capture.
- No new route has arguments. The participant ID is set on the Activity-scoped `RegistrationViewModel` (`setParticipant`) before navigating, the same way the existing flow calls `setResident`.
- Back from `participant_capture` returns to the Dashboard.
- The old `face_auth` → `navigateUp()` TODO in `RegistrationActivity` is gone.

## 3. API contract (CLF backend)

Called through the existing main Retrofit client on `BuildConfig.BACKEND_URL`. That client adds the operator JWT (`BearerTokenInterceptor`) and refreshes it on 401 (`TokenAuthenticator`). The interface is a new `ParticipantApi`, provided in `NetworkModule`. Paths are in `Urls.PARTICIPANTS` / `Urls.PARTICIPANT_BY_ID`.

| Call | Request | Status → `ParticipantError` |
|---|---|---|
| `POST clf/v1/participants` | `{"participant_id": "...", "reference_id": "..."}` | 201 (or 200) → success · 409 → `AlreadyExists` · 400 → `Invalid` · 404 / other → `Unexpected(code)` |
| `GET clf/v1/participants/{participant_id}` | — | 200 (or 201) → success · 404 → `NotFound` · 400 → `Invalid` · 409 → `AlreadyExists` (not expected) · other → `Unexpected(code)` |
| either | no response (`IOException`: offline, DNS, timeout, TLS) | `Network` |

- Response body: only `participant_id` is read, and it is optional. If it is missing, the ID we sent is used. Error bodies are closed without being read.
- `Unexpected(httpCode)` is a fifth case, beyond the four asked for. It covers 401/403 after refresh and 5xx, so those don't show up as "network" errors.
- Errors are returned as `ApiResult.Error` with the typed error in `errorData` (`toApiError()` / `participantError()`), the same pattern as `FaceAuthError`.
- Layers: `ParticipantApi` → `ParticipantRepository(Impl)` (HTTP → typed errors) → `ParticipantUseCase(Impl)` (trims and validates the ID, rejects a blank reference, and makes no call if either check fails) → ViewModels. They are bound in `RepositoryModule` / `UseCaseModule`.

## 4. Reference ID handling

- It is held only in `ParticipantFlowViewModel.referenceId`, a private in-memory field. It is not in UI state, a `SavedStateHandle`, a route, preferences, Room or logs.
- It is sent once, in the POST body. It is cleared on POST success and in `onCleared()`. After a 409 it is kept so another ID can be tried.
- `SensitiveRequests` makes `POST …/clf/v1/participants` bypass `HttpLoggingInterceptor` (logcat, BODY level) and Chucker (which stores bodies in its database). Both are debug-only. Other requests are logged as before.
- `ParticipantRepositoryImpl` does not use `ResponseHandler`, because that prints stack traces and logs exceptions.
- `CreateParticipantRequest.toString()` prints `referenceId=<redacted>`.
- A 401 retry by `TokenAuthenticator` resends the same POST. This is still the one save, not a second use of the reference.
- Debug PID auth: `DebugFakePidAuthRepository` (in `src/debug`) returns `DEBUG-REF-<txnId>` and logs nothing. Release binds `NotConfiguredPidAuthRepository` through `src/release/.../PidAuthBindingModule`.

## 5. Capture-link changes (exact files and fields)

| File | Change |
|---|---|
| `model/capture/CaptureRequest.kt` | New field `participantId: String = ""` (`@SerializedName("participant_id")`). |
| `data/remote/network/MultipartHelper.kt` | `buildMetadataParts`: adds part **`participant_id`** when `participantId` is non-blank. `buildBatchMetadataParts`: adds **`participant_id_<index>`** the same way. Legacy resident uploads are byte-for-byte unchanged. |
| `data/entity/PendingCaptureEntity.kt` | New column `participantId TEXT NOT NULL DEFAULT ''`. |
| `data/AppDatabase.kt` | Version 6 → **7**, plus `MIGRATION_6_7` (`ALTER TABLE pending_captures ADD COLUMN participantId …`). The destructive fallback is still there, but this upgrade doesn't use it, so queued captures survive. |
| `data/dao/PendingCaptureDao.kt` | New `getByOwner(residentId, participantId)` and `incrementRetryCountForOwner(…)`. The old by-resident queries are kept. |
| `usecase/impl/CaptureQueueManagerImpl.kt` | Pending lookup, sync grouping and retry count are keyed by owner = (residentPseudonymId, participantId). Without this, all participants (resident ID `""`) would be batched together. `participantId` is copied to and from the queue entity. The queue file name and log labels use the participant ID when it is set. |
| `ui/registration/RegistrationViewModel.kt` | New in-memory `currentParticipantId`. `setParticipant(id)` cancels any running sequence, clears resident state, resets finger state (statuses from that participant's local queue) and then calls back. `setResident` clears the participant. `uploadCapture` puts `participantId = currentParticipantId` on every `CaptureRequest`. |

A participant capture sends `resident_pseudonym_id = ""` and `participant_id = <id>`. A legacy capture sends `resident_pseudonym_id = <pseudonym>` and no `participant_id`.

**Candidates for removal** (kept, as asked):
- `CaptureRequest.residentPseudonymId` and the multipart parts `resident_pseudonym_id` / `resident_pseudonym_id_<i>`.
- `PendingCaptureEntity.residentPseudonymId` and the DAO's `getByResidentId`, `observeByResidentId`, `incrementRetryCount` and `deleteByResidentAndFingerType`.
- `ResidentInput` (refId / DOB / gender), `residentNavArguments` / `residentInput()`, and the `consent`, `capture_method` and `registration` routes with their refId/dob/gender path arguments.
- The UID-entry screen (`UidEntryRoute`, `UIDEntryViewModel`) and the "+ New Collection" bottom button that opens it.
- `ResidentUseCase.lookupResident` / `ResidentLookupRequest` (`resident_ref_id`, `date_of_birth`, `gender`) and `postResidentConsent` / `ResidentConsentRequest`.
- In `RegistrationViewModel`: `currentResident`, `currentResidentId`, `isConsented`, `setResident`, `lookupResidentAndCreateSession` and `postResidentConsent`. `registerUser` and `saveRegisteredImagesToGallery` also use `currentResident.refId`.
- `RegistrationUiState.residentPseudonymId` and `isLookingUpResident`.
- `DashboardRoute(residentPseudonymId)`.

## 6. Tests

| Test | Source set | Covers |
|---|---|---|
| `registration/participant/ParticipantRepositoryImplTest` (11) | `test` | 201/200 success and request body; empty body; 409 → AlreadyExists; 400 → Invalid; GET 404 → NotFound; POST 404 → Unexpected; IOException/timeout → Network; 401/403/500/503 → Unexpected(code); error messages and data never contain the reference; `toString` redaction. |
| `registration/participant/ParticipantIdValidationTest` (6) | `test` | Valid and invalid IDs (length 0/64/65, spaces, dots, slashes, unicode, `%`, `+`); trimming; UI-state submit gating; the use case rejects bad IDs and blank references before calling the repository and sends the trimmed ID. |
| `registration/participant/ParticipantCaptureLinkTest` (4) | `test` | `participant_id` in single and batch multipart; legacy upload has no `participant_id`; only `POST …/participants` is treated as sensitive. |
| `face/di/PidAuthBindingDebugTest` (2) | `testDebug` | Debug binds `DebugFakePidAuthRepository`, which returns `DEBUG-REF-<txnId>`. |
| `face/di/PidAuthBindingReleaseTest` (2) | `testRelease` | Release binds `NotConfiguredPidAuthRepository` (`PID_AUTH_API_NOT_CONFIGURED`), and the fake class can't be loaded in release. |

To run release unit tests, `capture/build.gradle.kts` enables host tests for the release build type (`beforeVariants … hostTests[UNIT_TEST_TYPE].enable = true`). Without this, AGP 9 creates library unit tests for debug only.

There are no ViewModel or Compose UI tests: the project has no `kotlinx-coroutines-test` or Compose test dependencies.

## 7. Open items

1. **Real PID auth API.** Replace the debug fake and `NotConfiguredPidAuthRepository` with the UIDAI/AUA auth call that returns the real reference ID.
2. **Backend contract to confirm:** whether the response bodies match (`participant_id` only, or more); whether the 400 body has a field-level reason worth showing; whether the backend accepts `participant_id` on `/captures` and `/captures/batch` with an empty `resident_pseudonym_id`; and the server-side ID rules (case sensitivity, reserved IDs).
3. **Captured-finger status for participants.** The participant GET doesn't say which fingers are already on the server, so a returning participant starts with every finger "not captured", apart from ones still in the local queue. The resident lookup gave this before (`captured_fingers`, `pending_uploads`, `is_complete`).
4. **Consent.** The participant flow goes straight to capture. The old flow showed the consent screen and posted consent by `resident_pseudonym_id`. Decide whether consent now belongs to face auth or to a participant-scoped consent API.
5. **Reference ID on screen.** `FaceAuthScreen` still shows "Authenticated. Reference ID: …" in its success state. That is display only (FLAG_SECURE, not persisted or logged), but it could be shortened to "Authenticated." if the ID shouldn't be visible to the operator.
6. **Removing the legacy resident path** (section 5 list), plus a later DB migration that drops `residentPseudonymId`.
7. **Participant IDs in logs.** `CaptureQueueManagerImpl` logs the owner label (participant ID or resident pseudonym), as it did before for resident IDs. Drop it if participant IDs are considered personal data.

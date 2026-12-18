# Compose BOM bump report (Compose runtime 1.9.0 for faceRdModule 1.0.1)

Date: 2026-12-18 · Branch: `feature/face_auth`

## Why

faceRdModule 1.0.1 (`com.uidai:facerd:1.0.1`) crashes with
`NoSuchMethodError: Composer.shouldExecute(ZI)Z`. Its `classes.jar` calls
`androidx/compose/runtime/Composer.shouldExecute:(ZI)Z` 5 times, and that
method exists in Compose runtime 1.9.0 but not in 1.7.8, which we resolved before.

## Versions

| Entry in `gradle/libs.versions.toml` | Old | New | Notes |
|---|---|---|---|
| `composeBom` | `2024.12.01` | **`2025.08.00`** | |
| `kotlin` | `2.2.10` | `2.2.10` | unchanged, as required |
| `activityCompose` | `1.9.3` | `1.9.3` | unchanged; needs runtime ≥ 1.0.1 |
| `material3` | `1.3.2` | `1.3.2` | unchanged; same version BOM 2025.08.00 pins |
| navigation-compose (`navigationSafeArgs`) | `2.9.6` | `2.9.6` | unchanged; needs runtime ≥ 1.7.2 |
| `lifecycleViewmodelCompose` | `2.9.1` | `2.9.1` | unchanged; needs runtime ≥ 1.7.8 |

**BOM 2025.08.00 → Compose 1.9.0 confirmed** from
`androidx/compose/compose-bom/2025.08.00/compose-bom-2025.08.00.pom` on
Google Maven: `runtime`, `ui`, `foundation`, `animation` and `material` are
1.9.0, `material3` is 1.3.2 and `material-icons-extended` is 1.7.8 (icons
stopped at 1.7.8 upstream). No adjustment was needed.

**No other bumps needed:** each pinned library's POM asks for an older
Compose runtime (1.0.1 to 1.7.8, see the table), and the BOM's 1.9.0 wins
for all of them. Nothing pulls Compose above 1.9.0.

Resolved Compose versions (`:app:dependencies`, all configurations):

| Group | Old | New |
|---|---|---|
| `androidx.compose.runtime:*` | 1.7.8 | **1.9.0** |
| `androidx.compose.ui:*` | 1.7.8 | **1.9.0** |
| `androidx.compose.foundation:*` | 1.7.8 | **1.9.0** |
| `androidx.compose.animation:*` | 1.7.8 | **1.9.0** |
| `androidx.compose.material:material`, `material-ripple` | 1.7.8 | **1.9.0** |
| `androidx.compose.material:material-icons-*` | 1.7.8 | 1.7.8 |
| `androidx.compose.material3:material3` | 1.3.2 | 1.3.2 |

Note: Mitra's `gradle/libs.versions.toml` pins `composeBom = "2025.02.00"`
(Compose 1.7.8), so the 1.9.0 Mitra resolves to must come in transitively.
I didn't run Gradle in the Mitra repo to check, and nothing there was modified.

## Runtime resolution check

`./gradlew :app:dependencies | grep "compose.runtime:runtime:" | sort -u`:

```
|    |         +--- androidx.compose.runtime:runtime:1.7.0 -> 1.9.0 (*)
|    |         +--- androidx.compose.runtime:runtime:1.7.2 -> 1.9.0 (*)
|    |         +--- androidx.compose.runtime:runtime:1.9.0 (*)
|    |         |         +--- androidx.compose.runtime:runtime:1.7.8 -> 1.9.0 (*)
|    |         |         +--- androidx.compose.runtime:runtime:1.9.0
|    |         |         +--- androidx.compose.runtime:runtime:1.9.0 (*)
|    |         |         |         +--- androidx.compose.runtime:runtime:1.9.0 (*)
|    |         |         |         |         +--- androidx.compose.runtime:runtime:1.9.0 (*)
|    |         |         |         |         +--- androidx.compose.runtime:runtime:1.9.0 (c)
|    |         |         |         |         |         +--- androidx.compose.runtime:runtime:1.7.1 -> 1.9.0 (*)
|    |         |         |         |         |         +--- androidx.compose.runtime:runtime:1.7.5 -> 1.9.0 (*)
|    |         |         |         |         |         +--- androidx.compose.runtime:runtime:1.9.0 (*)
|    |         |    +--- androidx.compose.runtime:runtime:1.0.1 -> 1.9.0
|    |         |    +--- androidx.compose.runtime:runtime:1.0.1 -> 1.9.0 (*)
|    |         |    |         +--- androidx.compose.runtime:runtime:1.9.0 (*)
|    |         |    |         +--- androidx.compose.runtime:runtime:1.9.0 (c)
|    |         |    |         |         +--- androidx.compose.runtime:runtime:1.7.1 -> 1.9.0 (*)
|    |         |    |         |         +--- androidx.compose.runtime:runtime:1.7.5 -> 1.9.0 (*)
|    |         |    |         |         +--- androidx.compose.runtime:runtime:1.9.0 (*)
|    |         |    |         |         +--- androidx.compose.runtime:runtime:1.9.0 (c)
|    |         |    |         |         |         +--- androidx.compose.runtime:runtime:1.9.0 (*)
|    |    +--- androidx.compose.runtime:runtime:1.0.1 -> 1.9.0 (*)
|    |    +--- androidx.compose.runtime:runtime:1.9.0 (c)
```

**All 23 lines resolve to 1.9.0** (0 lines end in any other version).
Before the bump, the same command resolved every line to 1.7.8.

The debug APK's dex now contains
`Landroidx/compose/runtime/Composer;.shouldExecute:(ZI)Z` (checked with `dexdump`).

## Changed files

| File | Reason |
|---|---|
| `gradle/libs.versions.toml` | `composeBom` `2024.12.01` → `2025.08.00`, which gives Compose runtime 1.9.0 for the AAR. |
| `Decisions.md` | Decision-log entry for the bump. |
| `docs/compose_bump_report.md` (new) | This report. |

No source changes: the bump caused no Compose API compile errors.

`gradle/libs.versions.toml` diff for this change (the file also has the
earlier, still uncommitted `cameraCore` 1.4.2 → 1.6.1 change, covered in
`docs/aar_v5_update_report.md`):

```diff
@@ -31,3 +31,3 @@ tensorflowLite = "2.17.0"
 tensorflowLiteSupport = "0.5.0"
-composeBom = "2024.12.01"
+composeBom = "2025.08.00"
 activityCompose = "1.9.3"
```

## Build and tests

| Command | Result |
|---|---|
| `./gradlew :app:assembleDebug` | **PASS**, 0 errors |
| `./gradlew test` (`:capture:testDebugUnitTest`) | **PASS: 11 tests, 0 failures, 0 errors, 0 skipped** |
| `./gradlew :capture:compileReleaseKotlin` | **PASS** |

Unit tests: `GatewayCryptoTest` 8/8, `FaceConfigTest` 2/2, `ExampleUnitTest`
1/1. `:app` and `:facerd-compat` have no unit tests.

The build prints 5 Kotlin warnings, none caused by this bump: 3 parameter-name
mismatches in `CameraScreen.kt`, one annotation-target notice in
`OverlayView.kt`, and `Modifier.menuAnchor()` deprecated in
`DebugSettingsScreen.kt:144`, which comes from material3 1.3.2 (unchanged).

Not done: no device run. Opening `FaceAuthPreviewActivity` on a device is the
real check for the `NoSuchMethodError`. The finger-capture Compose screens
should also get a quick look on Compose 1.9.0.

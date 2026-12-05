# tototwende-app

The **TotoTwende** Android app ("Kid, let's go!"), a product of EELAM Innovations Limited.
One app, `com.eelam.tototwende`, with two enrolment procedures chosen at first launch: **parent
mode** on a parent's phone and **bus mode** on a school bus tablet (ADR-006, decided by the product
owner on 5 Dec 2026).

Confidential to EELAM Innovations Limited. Test cards and fake names only: no real children's data
until the DPIA and legal sign-off (developer notes `11-testing-qa.md` §3).

## Where the project documents live

The developer notes, mockups and brand guide are not copied here; they are the source of truth.
Until the repositories exist they are in the project folder (start at its `README.md`); their
default home is `tototwende-web/docs/` (`13-open-questions.md` Q29).

| Read | For |
|---|---|
| `developer-notes/07-android-apps.md` | This app: modules, first-launch chooser, mode switching, Play policy, bus mode, parent mode |
| `developer-notes/04-api-contracts.md` | API conventions and endpoints. The contract itself is `tototwende-web/contracts/openapi/api-v1.yaml`; this app pins a version of it in [contracts/](contracts/README.md) |
| `developer-notes/14-engineering-handbook.md` | Repositories, naming (§2), branching, definition of done, conventions (§5), local development (§6), design system (§9) |
| `developer-notes/11-testing-qa.md` §3 | The field tests this build is for (4 to 29 Jan 2027) |
| `developer-notes/12-delivery-plan.md` Phase 0 | What the field-test build must contain |
| `developer-notes/08-security-privacy.md` | Required before touching children's data |
| `logo/BRAND-GUIDE.md` | Logo, colours, the one app icon |
| `mockups/tablet.html`, `mockups/parent.html` | Bus mode and parent mode screens (sample data, not pixel specs) |

Docs in this repository:

| File | What |
|---|---|
| [contracts/README.md](contracts/README.md) | The pinned API contract, what the drift test checks, how to move the pin |
| [docs/field-test-build.md](docs/field-test-build.md) | Build, sign, install, enrol and configure the field-test build; what is uploaded where; what the export contains; known limits |

## Current state: field-test build (Phase 0)

Built for the field tests starting **4 Jan 2027**: "chooser stub + `feature/bus` field tools"
(`12-delivery-plan.md` Phase 0).

**Done**

- Opening: system splash (Splash Screen API), then a short animation of the logo (the smiling
  bus pops in, its tap waves light up, the name slides in; skippable, off when Android animations
  are off), then "How TotoTwende works" (three animated pages, first launch only, reopenable
  from the chooser).
- First-launch chooser (stub: parent mode not built, no enrolment, the choice is not stored).
- Bus mode: approved-device check (including Android 10 or later) and the "BUS MODE" badge.
- GPS accuracy test: p50/p95 of reported accuracy, CEP50/CEP95 against a surveyed point.
- NFC read test: UID, read time, random-UID detection.
- Route recording: 1 Hz fixes, Mark stop, Douglas-Peucker at 5 m, connectivity log, share of fixes
  under 5 m, battery result; survives screen off and recovers after a crash.
- Enrolment with a one-time code from the school dashboard (`POST /device/enrol`), for uploads.
- Upload with WorkManager and retries, in the `tototwende-web` contract (`api-v1.yaml`):
  `/device/gps-tests`, `/device/route-recordings`, and `/device/field-logs` for route connectivity
  (network generation and dBm) and NFC reads.
- Export: one zip (JSON + CSV) through the share sheet.
- Brand colours (handbook §9.3) and the green "smiling bus" launcher icon.
- English and Kiswahili strings (Kiswahili is a draft).

**Not yet**

- Parent mode (`feature/parent`), enrolment, storing the mode (`core/mode`, DataStore).
- Kiosk (Lock Task), handler PIN, coordinator PIN in front of the field tools.
- Trips, taps, pings, roster, the offline trip queue; card issue mode (`POST /device/card-reads`).
- Keystore-backed storage for the device token (`core/auth`); config fetch, revocation wipe.
- SQLCipher: must be on before any roster is stored (sprint S1).
- Design system: dark kiosk theme for bus mode, Poppins headings, Material Symbols Rounded icons
  (handbook §9.1 to §9.3).
- Debug-only "Simulate tap" and "Mock route" (handbook §6).
- Native-speaker review of the Kiswahili; ktlint, detekt, Robolectric tests.

## Modules

Layout follows `07-android-apps.md` §1.1. Modules not listed are not created yet.

```
app/                  com.eelam.tototwende: application, mode router, DI root, launcher icon
feature/onboarding/   intro animation, "How TotoTwende works", "How will this device be used?" chooser
feature/bus/          bus mode: device check, field tools, upload, export
core/model/           pure Kotlin: GPS, NFC, route shape, battery maths (unit-tested)
core/network/         device API client: enrol and field-test uploads (Retrofit, OkHttp, kotlinx.serialization)
core/database/        Room (schemas exported to core/database/schemas)
core/location/        fused location wrapper
core/nfc/             NFC reader mode wrapper
core/designsystem/    Compose theme, brand colours, large-touch components, logo layers (tools/split_dark_logo.py)
build-logic/          convention plugins: application ID, SDK levels, no-camera guard (N1)
```

Rules (`07-android-apps.md` §1.1): `feature/parent` and `feature/bus` never depend on each other;
features depend only on `core/*`; the application ID is set only in `build-logic`.

## Build and test

```
./gradlew test lintDebug assembleDebug assembleRelease
```

- Gradle 9.6, AGP 9.5, Kotlin 2.2, JDK 17+ (Android Studio's JBR works). compileSdk and targetSdk 37,
  minSdk 26; bus mode refuses Android 9 and below at runtime (`07-android-apps.md` §1.5).
- **Contract pin:** `contracts/` holds the pinned `tototwende-web` API contract; `ContractDriftTest`
  fails `test` when the app's request/response models drift from it. Moving the pin:
  [contracts/README.md](contracts/README.md).
- **CI:** `.github/workflows/ci.yml` runs the command above on every push and pull request.
- **No-camera guard (N1):** every assemble, bundle, install and check fails if the merged manifest
  has `CAMERA` or a dependency pulls in CameraX or ML Kit barcode.
- `./gradlew installDebug` installs on **every** connected device; use `adb -s <serial> install`
  to pick one.

Signing, installing on test tablets and server settings: [docs/field-test-build.md](docs/field-test-build.md).

## Conventions

From `14-engineering-handbook.md` §3 and §5:

- Trunk-based on `main`, short-lived `feat/…`, `fix/…`, `chore/…`, `spike/…` branches, Conventional Commits.
- MVVM with unidirectional data flow (ViewModel → `StateFlow<UiState>`); no business logic in composables.
- Every user-visible string in resources, in English **and** Kiswahili. Never the word "Absent".
  Never use the em dash character in UI text or documents.
- UTC in storage, `Africa/Nairobi` on screen. UUIDv7 `client_event_id` on every event; written to
  Room first, then uploaded.
- Status is shown by icon + colour + words, never colour alone.

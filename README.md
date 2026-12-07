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

## Current state: both modes built (version 1.0.0, not yet run against the real backend)

On top of the Phase 0 field-test build, both modes now work end to end against
[tools/mock_backend.py](tools/mock_backend.py), a contract-shaped mock. They have **not** been run
against `tototwende-web` yet. The contract pin is `tototwende-web@af321b3` (7 Dec 2026).

**Done**

- **Mode router** (`core/mode`, DataStore). The splash stays up until the stored mode is read. Then
  the intro plays, and the app opens parent mode, bus mode or the chooser. The mode is written only
  when the parent's SMS code is verified or the tablet's enrolment is accepted (notes 07 §1.2).
- **Secure storage** (`core/auth`): AES-GCM under Android Keystore keys, one store per mode. It
  holds the device token, the database passphrase and the parent refresh token.
- **Bus mode**
  - Setup: device check, then the enrolment code and a local coordinator PIN.
  - Before the trip: route and handler tiles, the handler's 6-digit PIN, and status pills (GPS
    accuracy, NFC, network, battery, queue).
  - The trip: big tap results, counters, next stop, manifest, manual marks (when the school allows
    them and the bus is stopped), delay and breakdown reports, emergency (press and hold), and the
    end-of-trip seat check with the children still on board listed.
  - Reports (delay, breakdown, emergency) are sent to the school dashboard
    (`POST /device/trips/{id}/events`), ahead of taps in the queue. The dialog shows "Sent",
    "Waiting for network" or "Refused".
  - Emergency shows the school office number in large text, with "Call the school office" when the
    tablet can place the call (a SIM, and no pin; under Lock Task only if the device policy
    allowlists the phone app). A coordinator sets the number in Field tools: the contract does not
    send it to the tablet yet.
  - Offline first: SQLCipher Room database and an ordered upload queue per trip (start, taps,
    events, taps, pings, end) on WorkManager.
  - A foreground location service during trips, heartbeats, and a roster refresh every 5 minutes.
  - Revocation wipe: back to the chooser, with a notice. It also stops a running trip's
    location service.
  - **Tablet lock** (notes 07 §2.1.3): Lock Task when the school's device policy (Android
    Management API) allowlists TotoTwende, screen pinning otherwise. The screen stays on for the
    whole trip. A tablet without a device policy can make TotoTwende its home app, so it opens
    again after a reboot. Diagnostics shows the lock and restart status.
  - The field tools sit behind the coordinator PIN. "Simulate tap" is in debug builds and the demo
    only.
  - **Card issue** (Field tools, then Issue cards): pick the office's open session by its 4-digit
    code, a transport coordinator claims it with their PIN, then each new card tapped goes to the
    office browser. The tablet shows only the last 4 characters of each UID and keeps none.
- **Demo mode:** "Try a demo with sample data" on the chooser runs parent or bus mode on sample
  data answered inside the app (`core/network/demo/DemoServer.kt`). No server, PC or SMS is needed.
  An amber Demo bar stays at the top. "Leave demo" erases everything the demo created. The link
  shows in debug builds, and in release builds made with `-Pdemo=true`.
- **Parent mode**
  - Phone number, then the SMS code (re-verification each term). The code fills itself in
    (SMS Retriever, no SMS permission) when the SMS ends with the app hash: see
    [tools/sms_app_hash.py](tools/sms_app_hash.py).
  - Privacy notice, then consent for each child.
  - Home: one card per child, with "No tap recorded" and never "absent". The last known list is
    shown offline. Pull to refresh. While a trip runs, the card shows the expected time at the
    child's stop (`GET /parent/children/{id}/live`, every 15 s while the screen is open).
  - History: 30 days, with manual and late taps labelled. Consent can be withdrawn there.
  - Account: notification preferences, language, the school office line, privacy, sign out (this
    phone or every phone), and "Use this device as a school bus tablet".
- **Release guard:** a signed release build fails if the API address is still the placeholder or
  is not `https://` (`:app:checkReleaseApiUrl`). Unsigned builds and `-Pdemo=true` builds pass.
- **API:** 28 endpoints. `ContractDriftTest` checks verbs, paths, parameters, bodies, responses,
  enums and limits against the pinned contract.
- **Release builds:** R8 rules in `core/network/consumer-rules.pro`. Without them every release
  call failed as "offline".
- **Code style and UI tests:** ktlint and detekt (`./gradlew ktlintCheck detekt`), Robolectric and
  Compose UI tests next to the unit tests.

**Not yet**

- Push notifications (FCM: no `google-services.json` yet). A bus map for parents: the app shows
  only the expected time, although `/live` also returns the bus position.
- A run against the real `tototwende-web` server.
- The tablet lock still has to be tried with EELAM's Android Management API policy on a real
  tablet (only screen pinning and a lab device owner were tried, on the emulator). Card issue has
  only been tried with "Simulate a card", not a real NFC card.
- Native-speaker review of the Kiswahili.

Open questions for the lead: [docs/open-questions-2026-12-06.md](docs/open-questions-2026-12-06.md).

## Modules

Layout follows `07-android-apps.md` §1.1. Modules not listed are not created yet.

```
app/                  com.eelam.tototwende: application, mode router, DI root, launcher icon
feature/onboarding/   intro animation, "How TotoTwende works", "How will this device be used?" chooser
feature/bus/          bus mode: setup, trips, taps, offline queue and sync, field tools, export
feature/parent/       parent mode: sign-in, privacy and consent, home, history, account
core/model/           pure Kotlin: GPS, NFC, route shape, battery maths (unit-tested)
core/network/         API client for device and parent endpoints (Retrofit, OkHttp, kotlinx.serialization)
core/database/        Room: field-test results, and the SQLCipher bus database (schemas in core/database/schemas)
core/auth/            Keystore-backed secure storage (device token, database passphrase, parent refresh token)
core/mode/            the stored app mode (DataStore)
core/location/        fused location wrapper
core/nfc/             NFC reader mode wrapper
core/designsystem/    Compose theme, brand colours, large-touch components, logo layers (tools/split_dark_logo.py)
build-logic/          convention plugins: application ID, SDK levels, no-camera guard (N1)
tools/mock_backend.py dev-only mock of the device and parent API, for emulator demos
```

Rules (`07-android-apps.md` §1.1): `feature/parent` and `feature/bus` never depend on each other;
features depend only on `core/*`; the application ID is set only in `build-logic`.

## Build and test

```
./gradlew ktlintCheck detekt test lintDebug assembleDebug assembleRelease
```

- `./gradlew ktlintFormat` fixes most style findings. Rules: `.editorconfig` and
  `config/detekt/detekt.yml`; `config/detekt/baseline.xml` holds findings older than the check.
  ktlint and detekt run as command-line tools on a JDK 21 toolchain (Gradle downloads it if needed).
- Gradle 9.9, AGP 9.5, Kotlin 2.2, JDK 17+ (Android Studio's JBR works). compileSdk and targetSdk 37,
  minSdk 26; bus mode refuses Android 9 and below at runtime (`07-android-apps.md` §1.5).
- **Contract pin:** `contracts/` holds the pinned `tototwende-web` API contract; `ContractDriftTest`
  fails `test` when the app's request/response models drift from it. Moving the pin:
  [contracts/README.md](contracts/README.md).
- **CI:** `.github/workflows/ci.yml` runs the command above on every push and pull request, then
  builds the demo and field-tools release (`-Pdemo=true -PfieldTools=true`).
- **No-camera guard (N1):** every assemble, bundle, install and check fails if the merged manifest
  has `CAMERA` or a dependency pulls in CameraX or ML Kit barcode.
- `./gradlew installDebug` installs on **every** connected device; use `adb -s <serial> install`
  to pick one.

Signing, installing on test tablets and server settings: [docs/field-test-build.md](docs/field-test-build.md).

### Show TotoTwende without any server (demo)

On the chooser, press **Try a demo with sample data**, then **As a parent** or **As a bus tablet**.
Everything is filled in or shown on screen: phone `0712 345 678`, code `123456`, enrolment code
`DEMO2026`, handler and coordinator PIN `123456`. On the trip screen, "Simulate a card tap" stands
in for a card. For a build to hand to schools or funders:
`./gradlew assembleRelease -Pdemo=true` (the release build otherwise has no demo link).

### The test server

The test server is `https://tototwende.eelaminnovations.co.ke/`. Build for it with
`./gradlew installDebug -PapiBaseUrl=https://tototwende.eelaminnovations.co.ke/`, or type the
address in the server field. Checked on 8 Dec 2026: every endpoint the app uses is there, and it
answers in the contract's format. Its minimum app version is 1.0.0 (`MIN_APP_VERSION_BUS` and
`MIN_APP_VERSION_PARENT` in its `.env`). Below that it answers `426 app_update_required`, which
the app shows as "This app version is too old". The app was raised from 0.2.0 to 1.0.0 on 8 Dec
2026 to get past it.

### Try both modes on the emulator against the mock backend

```
python tools/mock_backend.py              # 127.0.0.1:8090, prints the SMS codes
adb reverse tcp:8090 tcp:8090             # so the emulator reaches it as localhost
./gradlew installDebug
```

Put `http://localhost:8090/` in the server field: on the parent sign-in screen (debug builds only),
or in bus setup. On the Android 17 emulator image the app's own traffic to `10.0.2.2` times out
(see [docs/field-test-build.md](docs/field-test-build.md)), which is why `adb reverse` is used.

- Parent: phone `0712 345 678`, code `123456`.
- Bus: any 8-character enrolment code (for example `DEMO2026`), handler PIN `123456`, then use
  "Simulate tap" on the trip screen.
- Card issue: Field tools, then Issue cards, session `4821`. Mary W. (`123456`) is a coordinator,
  John K. is not. `curl localhost:8090/mock/close-issue` ends the session (a new one opens).
- SMS autofill on the emulator: `adb emu sms send 40404 "TotoTwende: your code is 123456.
iqFNgjhZ979"`
  (the debug build's hash).
- `curl localhost:8090/mock/revoke` shows the revocation wipe on the tablet's next call.
  `/mock/unrevoke` undoes it.
- **Tablet lock on a lab tablet or emulator:** a debug build can be made device owner with
  `adb shell dpm set-device-owner <applicationId>/com.eelam.tototwende.feature.bus.kiosk.LabDeviceAdminReceiver`.
  It then locks without asking. This works only on a device with no accounts. A school wipe (or
  `/mock/revoke`) ends device ownership again. Production tablets use the AMAPI policy instead
  (`07-android-apps.md` §2.1).

## Conventions

From `14-engineering-handbook.md` §3 and §5:

- Trunk-based on `main`, short-lived `feat/…`, `fix/…`, `chore/…`, `spike/…` branches, Conventional Commits.
- MVVM with unidirectional data flow (ViewModel → `StateFlow<UiState>`); no business logic in composables.
- Every user-visible string in resources, in English **and** Kiswahili. Never the word "Absent".
  Never use the em dash character in UI text or documents.
- UTC in storage, `Africa/Nairobi` on screen. UUIDv7 `client_event_id` on every event; written to
  Room first, then uploaded.
- Status is shown by icon + colour + words, never colour alone.

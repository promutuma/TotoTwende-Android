# Field-test build: build, install, configure

For the field tests on routes, 4 to 29 Jan 2027 (developer notes `11-testing-qa.md` §3). This is
the Phase 0 "field-test build" of `12-delivery-plan.md`, the `feature/bus` field tools of
`07-android-apps.md` §2.7. Since version 0.2.0 the same app also has full bus mode and parent mode
(see the [README](../README.md)). The field tools now sit behind the coordinator PIN in bus mode.

Back to the [repository README](../README.md).

## What is in it

One app, `com.eelam.tototwende` (debug builds: `com.eelam.tototwende.debug`), ADR-006.
The launcher icon is the green "smiling bus" (`logo/BRAND-GUIDE.md` §7); there is no separate bus icon.

- Every start: the splash, then a short logo animation (tap to skip). The first start on a device
  also shows **"How TotoTwende works"** (three pages: the tap, what parents see, privacy); the
  chooser's button reopens it.
- First launch: **"How will this device be used?"** (`07-android-apps.md` §1.2). "School bus
  tablet" runs the device check and enrolment. The mode is stored once enrolment succeeds, and the
  app opens in bus mode from then on.
- Bus mode field tools: approved-device check, GPS accuracy test, NFC read test, route recording
  (marked stops, connectivity log, share of fixes under 5 m, battery result), saved results,
  **upload** and **export**. Every bus-mode screen shows the navy "BUS MODE" badge.
- The field tools open from **Field tools** on the bus home screen, after the coordinator PIN chosen
  at enrolment (`07-android-apps.md` §2.2; stored on the tablet only, see the open questions).
- **Issue cards** (in the field tools, needs an enrolled tablet with NFC): the school office opens
  a card session on the dashboard Cards page and reads out its 4-digit code. Pick that session,
  then a transport coordinator (marked on the dashboard Handlers page) enters their own PIN. Tap
  each new card; the office links it to a pupil on their screen. A session lasts 10 minutes. The
  tablet shows only the last 4 characters of each card and keeps nothing.
- **Reports during a trip:** Report delay, Breakdown and Emergency (press and hold 3 s) go to the
  school dashboard. With no network they wait in the queue and go first once it is back.
- **School office phone** (in the field tools): set the school office number before the first
  trip. Emergency shows it in large text with a "Call the school office" button. A pinned tablet,
  or one without a SIM, cannot open the phone app: the handler calls the number from a phone.
- Without enrolment or a server, the chooser's **Field tests (GPS, NFC, route), no setup needed**
  link opens the same tools. It stores no mode, and results upload later once the tablet is
  enrolled. The link shows in debug builds (`installDebug`) and in release builds made with
  `-PfieldTools=true`; a normal release build hides it.

## Build

```
./gradlew test lintDebug assembleDebug assembleRelease
```

The no-camera guard (N1) runs with every assemble, bundle, install and check.

### Signing a release

The release build is signed only when a keystore is configured; otherwise it is left unsigned.
Either create `keystore.properties` in the project root (git-ignored):

```
storeFile=/path/to/tototwende-release.jks
storePassword=...
keyAlias=...
keyPassword=...
```

or set `TOTOTWENDE_KEYSTORE`, `TOTOTWENDE_KEYSTORE_PASSWORD`, `TOTOTWENDE_KEY_ALIAS` and
`TOTOTWENDE_KEY_PASSWORD` (CI secrets). Create the key once and keep it with the project lead:

```
keytool -genkeypair -keystore tototwende-release.jks -alias tototwende -keyalg RSA -keysize 4096 -validity 10000
```

Losing this key means testers must uninstall before they can install a newer build. On Google Play,
Play App Signing holds the app signing key and this one becomes the upload key
(`10-devops-hosting.md` §4).

## Install on test devices

Sideload the signed release APK (`app/build/outputs/apk/release/app-release.apk`) on the three test
devices and each candidate school tablet:

```
adb -s <device-serial> install -r app-release.apk
```

Use `-s` when more than one device is connected: `./gradlew installDebug` installs on **every**
connected device.

## Configure uploads

Uploads use the device API of `tototwende-web` (`contracts/openapi/api-v1.yaml`), so the tablet
must be **enrolled** in a school first:

1. In the school dashboard (Devices), a school admin creates an enrolment code for the tablet.
   For the field tests use a test school, never a real one. The code is 8 characters, works once
   and expires after 15 minutes.
2. On the tablet: chooser → **School bus tablet** → device check → enrolment: the code, an optional
   tablet name, the server address and a 6-digit coordinator PIN, then **Enrol this tablet**
   (`POST /device/enrol`). The tablet keeps the device token in Keystore-backed storage, fetches
   its config and rosters, and opens bus mode. A tablet enrolled with an older build can also
   still enrol from **Field tools → Saved test results → Server settings**.

Results then upload by themselves whenever there is a network (WorkManager, with retries);
"Upload now" starts a run at once. If the school removes the tablet (the server answers
`device_revoked`), the tablet erases its trips, roster and token, goes back to the chooser and
says why. Field-test results are in a separate database and stay on it.

| Result | Endpoint | What is sent |
|---|---|---|
| GPS accuracy test | `POST /device/gps-tests` | Every fix with a reported accuracy (lat, lng, accuracy), the surveyed point if given. The server works out p50/p95/CEP and pass/fail itself. |
| Route recording | `POST /device/route-recordings` | The simplified shape (Douglas-Peucker, 5 m) and the marked stops. Arrives as a draft route. |
| Route connectivity | `POST /device/field-logs`, `kind: connectivity` | One sample per fix: network (`none`, `2g` to `5g`, `wifi`) and cellular signal in dBm. Up to 5,000 per log, so a long ride sends more than one. |
| NFC read test | `POST /device/field-logs`, `kind: nfc_read` | Every tap: card type (the card label), read time, success. |

The tablet's own summaries (p95, battery, offline stretches, random-UID cards) are not uploaded;
they are in the export. A route counts as uploaded only once its connectivity logs are stored too.

Release builds accept **HTTPS only**. Debug builds also allow plain HTTP, but to dev hosts only
(`14-engineering-handbook.md` §6):

| Host | When |
|---|---|
| `http://10.0.2.2:<port>` | The PC, from the Android emulator |
| `http://127.0.0.1:<port>` or `http://localhost:<port>` | After `adb reverse tcp:<port> tcp:<port>` (emulator or a USB-connected device) |
| A laptop's LAN IP | Add it as a `<domain>` in `app/src/debug/res/xml/network_security_config.xml` on your machine |

## Without a server

**Export all results** (Saved test results) writes one zip and opens the share sheet (email,
Drive, Bluetooth, USB). It contains:

| File | What |
|---|---|
| `field-tests.json` | Every result with everything the tablet measured (`export_version` 2). Richer than the upload bodies, so it is not in the upload format. |
| `gps_tests.csv`, `gps_samples.csv` | GPS test summaries and every fix. |
| `route_recordings.csv`, `route_points.csv`, `route_stops.csv` | Route summaries (including the battery result, share of fixes under 5 m, offline share), every fix with network type, signal level, cell generation and dBm, marked stops. |
| `nfc_tests.csv`, `nfc_attempts.csv` | NFC session summaries and every tap. |

The file name ends with the export time in UTC (`...-20270105-0641Z.zip`). Exporting does not change
upload status.

## How results map to the field tests

| Field test (`11-testing-qa.md` §3) | Where in the app | Pass criterion shown |
|---|---|---|
| GPS accuracy < 5 m | GPS accuracy test, 120 s at 1 Hz, optional surveyed point | p95 reported accuracy < 5 m **and**, with a reference, CEP95 < 5 m |
| GPS on a full route drive | Route recording | Share of fixes reporting accuracy under 5 m |
| NFC read reliability | NFC read test, 200 taps per card type | ≥ 99% first-tap success, read < 500 ms, no random-UID cards |
| Connectivity | Route recording | Time without network, longest offline stretch; every fix logs network type and signal |
| Battery | Route recording (unplugged, screen on) | More than 40% left after 2 h, projected from the ride's drain from a full battery; not judged if charging or under 30 min |
| Route recording | Route recording | Simplified shape for review in the dashboard |

The tap routine with handlers is observed and written up in the findings memo; the app does not record it.

## Known limits of this build

- The trip database (roster, taps, pings) is SQLCipher-encrypted, with the key in the Keystore. The
  field-test results database is not encrypted (it holds no children's data). Use test cards and
  fake names only.
- The device token is in Keystore-backed storage (`core/auth`). Tokens saved by older builds move
  there on first start.
- **Tablet lock.** A tablet enrolled in EELAM's Android Management API with TotoTwende allowlisted
  for Lock Task locks without asking. Any other tablet asks to **pin the screen** each time the app
  starts in bus mode; press "Got it". A pin can be undone by someone who knows the gesture. The
  screen stays on during the whole trip. To make the tablet open TotoTwende after a restart without
  a device policy: Diagnostics → **Choose the home app** → TotoTwende. A school wipe undoes it.
  The AMAPI route has not been tried yet (it needs EELAM's managed enterprise).
- The cell generation is the radio the modem is camped on (with 5G NSA, NR wins), which is close to
  but not always the data network. Route fixes recorded by builds before this one have no
  generation; their cellular samples are left out of the connectivity upload (they are in the export).
- Kiswahili strings are a draft and need review by a native speaker.
- On the Android 17 emulator image, the app's own traffic to the PC (`10.0.2.2`) timed out while the
  same app UID could connect from the shell (the image also wrongly reported the app as
  network-blocked). `adb reverse` works around it. Check uploads on a real tablet.

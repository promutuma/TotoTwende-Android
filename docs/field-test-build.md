# Field-test build: build, install, configure

For the field tests on routes, 4 to 29 Jan 2027 (developer notes `11-testing-qa.md` §3). This is
the Phase 0 "field-test build" of `12-delivery-plan.md`: first-launch chooser stub plus the
`feature/bus` field tools of `07-android-apps.md` §2.7.

Back to the [repository README](../README.md).

## What is in it

One app, `com.eelam.tototwende` (debug builds: `com.eelam.tototwende.debug`), ADR-006.
The launcher icon is the green "smiling bus" (`logo/BRAND-GUIDE.md` §7); there is no separate bus icon.

- First launch: **"How will this device be used?"** (`07-android-apps.md` §1.2). Stub: parent mode
  is not built; "School bus tablet" goes straight to the field tools, with no enrolment; the choice is
  not stored, so the chooser shows on every cold start.
- Bus mode field tools: approved-device check, GPS accuracy test, NFC read test, route recording
  (marked stops, connectivity log, share of fixes under 5 m, battery result), saved results,
  **upload** and **export**. Every bus-mode screen shows the navy "BUS MODE" badge.
- The field tools are open to anyone holding the tablet: the coordinator PIN of `07-android-apps.md`
  §2.2 is not built yet.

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

On the tablet: **Saved test results → Server settings**: the server address and the field-test
upload token from the project lead. Results then upload by themselves whenever there is a network
(WorkManager, with retries); "Upload now" starts a run at once. The request bodies are in
[field-test-upload-api.md](field-test-upload-api.md).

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
| `field-tests.json` | Every result, in the exact upload format (can be replayed to the server). |
| `gps_tests.csv`, `gps_samples.csv` | GPS test summaries and every fix. |
| `route_recordings.csv`, `route_points.csv`, `route_stops.csv` | Route summaries (including the battery result, share of fixes under 5 m, offline share), every fix with network type and signal, marked stops. |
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

- Not encrypted at rest: SQLCipher comes before any roster is stored (sprint S1). Use test cards and
  fake names only.
- The upload token is stored in app-private preferences (backup is off). Real bus mode keeps its
  device secret in the Keystore (`core/auth`).
- No kiosk mode, no enrolment, no coordinator PIN, no parent mode.
- Design system is partly applied: brand colours and the launcher icon are in; the dark kiosk theme for
  bus mode, Poppins headings and Material Symbols Rounded icons (`14-engineering-handbook.md` §9) are not.
- Kiswahili strings are a draft and need review by a native speaker.
- On the Android 17 emulator image, the app's own traffic to the PC (`10.0.2.2`) timed out while the
  same app UID could connect from the shell (the image also wrongly reported the app as
  network-blocked). `adb reverse` works around it. Check uploads on a real tablet.

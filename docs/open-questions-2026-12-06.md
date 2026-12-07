# Open questions from the overnight build (6 Dec 2026)

These came up while building parent mode, bus mode trips and the mode router. Where I had to choose
to keep going, the choice is noted. Each one is easy to change.

## Needs a decision

1. **Riders without consent are not on the manifest, so the end-of-trip seat check does not list
   them.** This follows the contract (N4: `trackable: false` is "not put on a trip manifest").
   But a child whose parent said "Not now" still rides. If they tap on, the tablet shows "no
   consent", and they are not counted when the handler ends the trip. Is that safe enough? An
   option: keep them on the manifest and in the seat check with no parent alerts, and leave out
   only what parents see. *Kept as the contract says.* **Recommended: count them.** Proposed to
   the backend in `contract-change-proposal-2026-12-06.md` (§1).
2. **The coordinator PIN is local.** The contract has no endpoint to check it, so bus setup asks
   for a 6-digit PIN and stores a PBKDF2 hash on the tablet. It guards the field tools only.
   Should the school set it from the dashboard instead (part of `GET /device/config`)?
   **Recommended:** coordinators are handlers marked on the dashboard, checked by the server, as
   the newer contract already does for release requests. See `contract-change-proposal-2026-12-06.md` (§2).
   **Partly settled on 7 Dec (Q21):** the contract at `af321b3` marks coordinators on the
   dashboard and checks them on the server when a card issue session is claimed. Card issue uses
   that. The field tools are still behind the local PIN, because the contract has no endpoint to
   check a coordinator PIN outside card issue. Still open: move the field tools to the server
   check too?
3. **Delay, breakdown and emergency reports.** **Done on 7 Dec:** they are now sent
   (`POST /device/trips/{id}/events`, in the contract since `af321b3`), ahead of taps in the
   queue, and the dialog shows whether the school has them. **Call button done on 7 Dec:**
   Emergency shows the school office number and "Call the school office". The tablet gets no
   office number from the server yet, so a coordinator enters it in Field tools ("School office
   phone"). Proposed to the backend: `settings.office_phone` in `GET /device/config`. A pinned
   tablet cannot open the phone app, so the dialog then says to call from a phone; an AMAPI
   policy should allowlist the dialer for Lock Task.
4. **The privacy summary's points need sign-off.** These are: what we use, what we never do, who
   can see it, how long we keep it (bus locations 30 days, taps for the school year), and your
   choice. I wrote them from the developer notes. The retention periods in particular must match
   `08-security-privacy.md` and the DPIA before any real parent sees them. The full notice text
   comes from the server. **Checked on 6 Dec:** it doesn't match the notes (bus locations 90 days
   by default, taps 12 months; it also leaves out tap location, EELAM staff and the message
   providers). See `privacy-summary-check-2026-12-06.md`. Not approved.
5. **The production API address.** Release builds point at the placeholder
   `https://api.tototwende.example/` (set it with `-PapiBaseUrl=…`). **Guard added on 7 Dec:**
   a signed release now fails to build with the placeholder or a non-https address. The address
   itself is still to be chosen.
6. **Field tests from the chooser.** Added on 6 Dec after the field tests went missing: bus mode
   now needs enrolment first. The chooser has a link "Field tests (GPS, NFC, route), no setup
   needed". It opens the field tools without enrolment and stores no mode. **Done:** it shows only
   in debug builds and in release builds made with `-PfieldTools=true`, so the pilot release
   doesn't have it. Once a tablet is enrolled, the field tools also open from bus home with the
   coordinator PIN.

7. **Demo mode and tablet lock (built 6 Dec, after the overnight build).**
   - The demo link shows in debug builds and in release builds made with `-Pdemo=true`. Should a
     demo build go to schools and funders as its own APK, or is the debug build enough?
   - The lock follows notes 07 §2.1: AMAPI Lock Task, screen pinning as the fallback, plus an
     optional "home app" so a tablet without a policy opens TotoTwende after a reboot. Pinning asks
     for confirmation each time the app starts in bus mode. Is that acceptable for the field
     tests, or should pinning be asked only once per day?

## Waiting on something outside the app

8. **The real backend was not tested.** `tototwende-web` did not build locally on 6 Dec: `go run .`
   reported missing `go.sum` entries for the webauthn packages. That comes from in-progress passkey
   work in the other session, so I did not touch `web-engine`. Everything was checked against
   `tools/mock_backend.py`, which follows the pinned contract. **7 Dec:** `go build` now finishes
   without errors, but the server has not been run with a database yet. The first run against the
   real server is still the next thing to do.
9. **Push notifications** need a Firebase project and `google-services.json`. The notification
   preference switches are already saved to the server.
10. **Live bus map.** **Partly done on 7 Dec:** `GET /parent/children/{id}/live` is in the
    contract. While a trip runs, home shows the expected time at the child's stop ("Expected at
    Adams Arcade at 5:07 PM", or "around" when the server's confidence is low), checked every
    15 s while the screen is open. There is no map yet. **Note:** the consent screen's text from
    the server mentions "The bus on a map", which the app does not show. Either the text or the
    app should change.
11. **The Kiswahili needs a native-speaker review** (spreadsheet ready:
   `translation/kiswahili-review-2026-12-06.xlsx`; regenerate with `python tools/export_strings.py . <out.xlsx>`), especially the 110 new parent-mode strings and
   the new bus-mode strings. They are drafts.
12. **The SMS app hash.** The sign-in code now fills itself in (SMS Retriever), but only when the
    server's SMS ends with the app's 11-character hash. It depends on the signing key: the debug
    build's is `iqFNgjhZ979`. Once the release key (or Play App Signing) is settled, run
    `python tools/sms_app_hash.py --cert <certificate>` and give the result to the server team.

## Notes from testing (no decision needed)

- **Port 8000 is taken on this PC** by another (Laravel) app. That is why the mock runs on 8090.
  The debug default `http://10.0.2.2:8000/` will reach that app, not TotoTwende, until it is
  stopped.
- **The app's traffic to `10.0.2.2` timed out on the Android 17 emulator**, as already noted in
  `docs/field-test-build.md` (the shell could connect, the app could not). Use
  `adb reverse tcp:8090 tcp:8090` and `http://localhost:8090/`.
- **Android Studio holds lint jars open** in `core/designsystem/build/intermediates/lint-cache`.
  While it is open, `lintDebug` and `assembleRelease` fail on that module with "file in use".
  Close Android Studio, or run `assembleRelease -x :core:designsystem:lintVitalAnalyzeRelease`.
  That module did not change tonight.
- **Location switched on or off while the bus home is open** now shows straight away. A
  permission granted in Settings is picked up when the app is resumed.
- **Fixed during the emulator run on 7 Dec (second round):** on a phone-sized screen the field
  tools grid cut off tile titles; the grid now needs a tablet's height and smaller screens get a
  scrolling list.
- **Fixed during the emulator run on 7 Dec:** the card issue list clipped after one card, and the
  big result text overlapped itself on a phone-sized screen. The Field tools footer still said the
  coordinator PIN and movement lock were missing. All fixed.
- **Fixed during the emulator run:**
  - Release builds failed every API call. R8 stripped the generic signatures Retrofit needs. Fixed
    with rules in `core/network/consumer-rules.pro`. This also affected the field-test uploads in
    earlier release builds.
  - The bus home crashed once GPS had a fix (format string type). Fixed.
  - Location permission granted after the first screen was never picked up. Fixed: it is checked
    again on resume.
  - The bus setup was not locked to landscape. The "checked every seat" label did not toggle the
    checkbox (the whole row is now the touch target). The trip counters wrapped mid-word on small
    screens. All fixed.
  - The chooser still said parent mode was missing. Fixed.

# Proposal: contract changes from the Android side

**For:** the backend team (`tototwende-web`) and the product owner.
**From:** the Android app work, 6 December 2026.
**Status:** proposal. The app follows the current contract until this is agreed.
**Update, 7 Dec 2026 (contract `af321b3`):** §1 is not in the contract yet (the manifest is still
the trackable children only). §2 is partly adopted: card issue checks a coordinator's own handler
PIN on the server (`POST /device/card-issue-sessions/{id}/claims`, `422` when the handler is not a
coordinator), as release requests already did. There is still no `is_coordinator` on roster
handlers and no general coordinator check, so the other field tools stay behind the PIN set on the
tablet.

Both changes come from building the bus tablet against the pinned contract
(`android/contracts/openapi/api-v1.yaml`). I also checked the newer working copy in
`web-engine/contracts/openapi/api-v1.yaml`: neither change is covered there yet.

---

## 1. Count every child on the bus, including those without consent

### Problem

N4 says: "A student without active consent cannot be put on a trip manifest and gets no
alerts." The contract applies this to the tablet too:

- `POST /device/trips`: "The manifest is the route's trackable children only (N4)."
- `GET /device/roster`: `trackable: false` "is not put on the manifest".

The end-of-trip seat check uses the manifest. So a child whose parent chose "Not now" still rides
the bus, but **is not on the handler's list and is not counted** when the handler checks that
every child got off. The seat check exists so no child is left on a bus. Whether a parent wants
alerts should not decide whether the child is counted.

### Proposal

Split N4 into what parents see and what the handler needs for safety:

| | With consent | Without consent (proposed) | Without consent (today) |
|---|---|---|---|
| On the handler's list and seat check | yes | **yes** | no |
| Tap shown on the tablet | yes | yes, marked "Counted only" | "No consent" |
| Alerts, history and live map for parents | yes | no | no |
| Tap stored on the server with the child's id | yes | **no**: `student_id` null, `uid_hash` only, `result: no_consent` | stored with `result: no_consent` |

### Contract changes

1. **N4 wording** (01-product-brief): "A student without active consent gets no alerts, and no
   trip record is kept against their name. The handler still counts them on the tablet."
2. **`POST /device/trips` response:** the manifest lists the route's assigned students, each with
   `trackable`. Today it lists trackable students only.
3. **`GET /device/roster`:** wording only. `trackable: false` students are already sent; the text
   changes from "not put on the manifest" to "on the manifest for the head count only".
4. **`POST /device/taps`:** for `no_consent` taps the server stores `student_id = null` (keep
   `uid_hash` for duplicates and disputes) and never alerts, as today.
5. **Data protection:** the legal basis for counting a child without parental consent is the
   school's duty of care while the child is on the bus. That needs a line in the DPIA and
   counsel's agreement, because 08-security-privacy says consent flows are confirmed by counsel.

### App side (ready to build once agreed)

- The seat check and "Who is on the bus" list everyone, with non-consented riders marked
  "Counted only, parent not told".
- Their taps count on the tablet during the trip. Nothing about them is shown to parents.

---

## 2. Coordinator access to field tools: use the dashboard's coordinator handlers

### Problem

07-android-apps §2 puts the field tools (GPS test, route recording, card issue mode) behind a
**coordinator PIN**. The pinned contract has no way to check one, so the app asks for a 6-digit
PIN at tablet setup and keeps a hash on the tablet. That means:

- whoever set up the tablet knows the PIN;
- it cannot be changed from the dashboard if it leaks;
- a forgotten PIN means wiping the tablet.

The newer contract already has the right model for releasing a tablet (`POST
/device/release-request`): a coordinator is a **handler marked as coordinator on the dashboard
Handlers page**, using their own handler PIN, checked by the server with the same lock as trip
start (5 wrong in an hour → `423`). The mockups also mention sending a "coordinator PIN hash" in
`GET /device/config`.

### Proposal

Reuse the release-request model for field tools. Don't send any PIN hash to the tablet: a
6-digit PIN can be guessed from its hash in seconds, so the server must do the check.

1. **`GET /device/roster`, `handlers[]`:** add `is_coordinator: boolean`, so the tablet can show
   only coordinators in the field-tools sign-in.
2. **New `POST /device/coordinator-check`:** `{ handler_id, pin }` →
   - `204`: correct;
   - `401 pin_invalid`: wrong PIN, counts towards the handler lock;
   - `423 handler_locked`: too many wrong PINs;
   - `422`: not a coordinator.

   It uses the same rate limit and lock as trip start and release requests, and it is logged in
   the audit log (who opened field tools, on which tablet, when).
3. **Offline:** GPS tests and route recordings are often done where the signal is weak. After a
   successful check, the tablet may open field tools for that coordinator for **12 hours**
   without asking the server again. The value could live in `tenant_settings`.
4. **Drop the "coordinator PIN hash" idea** from `GET /device/config` (mockup screens.json).

### App side (ready to build once agreed)

- **Built for card issue (7 Dec):** pick your name, enter your own PIN, the server checks it. A
  handler who is not a coordinator sees "This person is not marked as a transport coordinator on
  the dashboard. Ask the school office."
- The field-tools sign-in becomes: pick your name (coordinators only), enter your PIN.
- The PIN set on the tablet stays only in field-test builds, until the endpoint exists.

---

## 3. The school office number on the tablet (added 7 Dec 2026)

Emergency on the tablet now tells the handler to call the school office and offers a call
button. `GET /device/config` has no office number, so a coordinator types it into the tablet.
**Proposal:** add `settings.office_phone` (E.164, the school office line from the school
profile, the same value parents get as `school.office_phone`; never a driver or handler number,
N10). The tablet would use it and drop the typed one. `settings` already allows new keys in v1.

---

## Questions for the backend team

1. Do you agree that `no_consent` taps should be stored without `student_id`?
2. Is a 12-hour offline window for coordinators acceptable, and should it be per school?
3. Which sprint could these land in? The head count (1) matters before any pilot with real
   children. Coordinator access (2) can follow the field tests.

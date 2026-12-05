# Field-test upload API (proposal for `tototwende-web`)

Status: **proposal from the Android side** (`tototwende-app`), for the Phase 0 "upload endpoint for
field-test data" in `tototwende-web` (developer notes `12-delivery-plan.md` Phase 0).

The contract source of truth is `tototwende-web/contracts/openapi/api-v1.yaml` (`04-api-contracts.md`).
Once these bodies are in that file, delete this page: the app then pins that contract version and its
CI checks for drift (`14-engineering-handbook.md` §1).

Back to the [repository README](../README.md).

The app's client is `core/network/.../FieldTestApi.kt`; the bodies are `FieldTestPayloads.kt`.
The export zip on the tablet contains the same bodies (`field-tests.json`), so an exported file can
be replayed to these endpoints.

## Endpoints

| Method | Path | In the v1 contract? |
|---|---|---|
| POST | `/api/v1/device/gps-tests` | Yes (`04-api-contracts.md` §3), body not yet specified |
| POST | `/api/v1/device/route-recordings` | Yes (`04-api-contracts.md` §3), body not yet specified |
| POST | `/api/v1/device/nfc-tests` | **No: proposed.** `11-testing-qa.md` §3 sends NFC results to a spreadsheet; until this exists the app keeps NFC sessions pending (and they are in the export). |

One record per request. Route recordings carry every 1 Hz fix (about 1 MB for a 2-hour ride).

## Conventions (`04-api-contracts.md` §1)

- JSON, `snake_case`, UTF-8. Timestamps ISO-8601 UTC with `Z` (milliseconds included).
  Coordinates `{ "lat": -1.292100, "lng": 36.821900 }`, 6 decimals.
- Every body has `client_event_id` (UUIDv7, made on the tablet). **Idempotent on it**: a repeat
  must return `2xx` or `409`, never create a second row. The tablet retries after lost responses.
- Headers: `Authorization: Bearer <field-test upload token>`, `X-App-Version`, `X-App-Platform: android`,
  `X-App-Mode: bus`, `Accept-Language: en|sw`.
- Errors: RFC 9457 `application/problem+json` with a stable `code`.

### Auth for the field tests

There is no enrolment yet, so the tablet sends a **field-test upload token** typed in on
the tablet (Results → Server settings), with the server address. The backend issues one token per test
team and can revoke it. Real bus mode replaces this with the enrolled device token (`04-api-contracts.md` §2).

## How the tablet reads responses

| Response | Tablet does |
|---|---|
| `2xx`, `409` | Marks the record **uploaded**. |
| `400`, `422` | Marks it **rejected**, shows `HTTP <status> · <code> · <detail or title>` on the result card, keeps it in exports. |
| `401`, `403` | Stops the run; shows "token refused, check Server settings". Records stay pending. |
| `404` | Skips that kind for this run (endpoint not built yet); records stay pending. |
| Anything else, timeouts, no network | Records stay pending; WorkManager retries with backoff (30 s, doubling). |

## Bodies

### `POST /gps-tests`

```json
{
  "client_event_id": "01a247fc-eedb-7829-8926-738d6f46298e",
  "run_at": "2027-01-05T06:41:02.123Z",
  "location_label": "School gate",
  "tester_name": "A. Tester",
  "duration_s": 120,
  "threshold_m": 5.0,
  "samples": 113,
  "accuracy_p50_m": 3.8, "accuracy_p95_m": 4.6, "accuracy_max_m": 6.1,
  "reference": { "lat": -1.292100, "lng": 36.821900 },
  "cep50_m": 2.9, "cep95_m": 4.4, "offset_max_m": 5.2,
  "result": "pass",
  "fail_reasons": [],
  "device": { "model": "Samsung SM-X200", "os_version": "14", "app_version": "0.1.0" },
  "fixes": [
    { "ts": "2027-01-05T06:41:03.001Z", "lat": -1.292101, "lng": 36.821903, "accuracy_m": 3.9, "speed_mps": 0.0, "provider": "fused" }
  ]
}
```

- `reference`, `cep*`, `offset_max_m` are `null` when no surveyed point was entered.
- `fail_reasons` values: `TOO_FEW_SAMPLES`, `ACCURACY_P95_ABOVE_THRESHOLD`, `CEP95_ABOVE_THRESHOLD`.
- Maps onto the server's `gps_accuracy_tests` (`03-data-model.md` §3.2): `run_at`, `location_label`,
  `samples`, `tester_name` and `result` match; `accuracy_p50_m`/`p95_m`/`max_m` → `p50_m`/`p95_m`/`max_m`;
  `reference` → `known_point`. The table has one `offset_from_known_m` where the app sends CEP50, CEP95
  and the largest offset: proposed to store `cep95_m` there (it decides pass or fail) or add the columns.
  `device_id` comes from the token on the server, not the body. `fixes` can go to a child table or be
  dropped after the findings memo.

### `POST /route-recordings`

```json
{
  "client_event_id": "01a247f8-2e10-76fb-8274-c22c8a4213ca",
  "route_name": "Githurai",
  "direction": "am",
  "recorder_name": "A. Tester",
  "started_at": "2027-01-06T05:30:00.000Z",
  "ended_at": "2027-01-06T06:42:10.000Z",
  "status": "finished",
  "shape": [ { "lat": -1.199998, "lng": 36.880400 }, { "lat": -1.205698, "lng": 36.895600 } ],
  "length_m": 1898.35,
  "raw_points": 4330, "shape_points": 4302,
  "accuracy_p95_m": 6.2,
  "under_5m_share": 0.71,
  "offline_share": 0.12,
  "longest_offline_s": 200, "longest_offline_m": 1500.0,
  "battery": { "start_pct": 100, "end_pct": 81, "charging_seen": false },
  "stops": [
    { "seq": 0, "name": "", "marked_at": "2027-01-06T05:41:12.000Z", "location": { "lat": -1.199998, "lng": 36.885997 }, "accuracy_m": 4.0, "point_seq": 672 }
  ],
  "points": [
    { "seq": 0, "ts": "2027-01-06T05:30:01.000Z", "lat": -1.199998, "lng": 36.880400, "accuracy_m": 4.0, "speed_mps": 0.0, "heading": null, "network": "wifi", "signal_level": 4 }
  ],
  "device": { "model": "Samsung SM-X200", "os_version": "14", "app_version": "0.1.0" }
}
```

- `status`: `finished`, or `interrupted` (app or tablet stopped mid-ride; saved up to the last fix).
- `shape`: Douglas-Peucker at 5 m over fixes with accuracy ≤ 20 m, in driving order → `route_shapes` **draft**;
  an admin reviews and publishes it in the dashboard (`07-android-apps.md` §2.7).
- `route_shapes` (`03-data-model.md` §3.2) needs a `route_id`; field-test recordings only carry the
  `route_name` typed on the tablet (routes are not in the system yet). The server keeps the recording as a
  draft and an admin links it to a route when publishing.
- `stops[].name` may be empty: admins name stops when publishing. `point_seq` places the stop on `points`.
- `points[].network`: `none`, `wifi`, `cellular`, `other`, or `null`; `signal_level` 0–4 or `null`
  (Wi-Fi-only tablets). This is the connectivity map for `11-testing-qa.md` §3.
- `under_5m_share`: share of fixes reporting accuracy strictly under 5 m (route-drive GPS figure, `11-testing-qa.md` §3).

### `POST /nfc-tests` (proposed)

```json
{
  "client_event_id": "...",
  "started_at": "...", "ended_at": "...",
  "card_label": "MIFARE Ultralight EV1", "tester_name": "A. Tester", "conditions": "tilted, quick taps",
  "target_taps": 200, "attempts": 200, "successful_reads": 198, "failed_reads": 1, "missed": 1,
  "success_rate": 0.99, "unique_cards": 3,
  "read_p50_ms": 41.0, "read_p95_ms": 88.0, "read_max_ms": 140.0,
  "rapid_repeats": 2, "random_uid_cards": 0,
  "result": "pass", "fail_reasons": [],
  "device": { "model": "...", "os_version": "...", "app_version": "..." },
  "attempt_log": [
    { "seq": 0, "at": "...", "outcome": "read_ok", "uid": "04A1B2C3D4E5F6", "techs": ["NfcA", "MifareUltralight"], "sak": 0, "atqa": "4400", "read_ms": 41.0, "error": null }
  ]
}
```

**Privacy:** field tests use test cards and fake names only (`11-testing-qa.md` §3), so raw card UIDs are sent;
they are needed to spot cards with random UIDs. Real taps never send a raw UID (`uid_hash` only).

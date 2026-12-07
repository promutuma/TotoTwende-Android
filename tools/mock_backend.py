"""
Mock TotoTwende backend for emulator demos and manual testing. DEV ONLY.

Implements the device and parent endpoints the app calls, with the shapes of the pinned
contract (android/contracts), in memory. It is not the real backend (web-engine): no
database, no SMS, no auth rules beyond the basics. Use it when web-engine is not running.

    python tools/mock_backend.py            # listens on 127.0.0.1:8090
    # emulator: server address http://10.0.2.2:8090/

Fixed demo data:
    enrolment code   DEMO2026  (any 8 characters work)
    handler PIN      123456    (Mary W. and John K.; Mary W. is the transport coordinator)
    card issue       session code 4821, always open (GET /mock/close-issue closes it)
    parent phone     0712 345 678, SMS code 123456 (printed here, never sent)
    card UIDs        04A1B2C3D4E5F6 (Amani), 04112233445566 (Baraka), 04AABBCCDDEEFF (Neema)
    uid_hash_key     demo-key  (hash = hex HMAC-SHA256(key, upper-case hex UID))
    GET /mock/revoke (or /mock/unrevoke) makes every device call answer 401 device_revoked.
"""
import hashlib
import hmac
import json
import re
import sys
import uuid
from datetime import datetime, timedelta, timezone
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, urlparse

KEY = "demo-key"


def uid_hash(uid):
    return hmac.new(KEY.encode(), uid.upper().encode(), hashlib.sha256).hexdigest()


def now():
    return datetime.now(timezone.utc)


def iso(t):
    return t.strftime("%Y-%m-%dT%H:%M:%SZ")


HANDLERS = [{"id": "h1", "name": "Mary W."}, {"id": "h2", "name": "John K."}]
PIN = "123456"
ROUTES = [
    {"id": "r1", "name": "Route 1 · Ngong Road", "direction": "am"},
    {"id": "r2", "name": "Route 1 · Ngong Road (home)", "direction": "pm"},
]
STOPS = [
    {"id": "st1", "name": "Adams Arcade", "sequence": 1, "location": {"lat": -1.3005, "lng": 36.7790}},
    {"id": "st2", "name": "Junction Mall", "sequence": 2, "location": {"lat": -1.2990, "lng": 36.7620}},
    {"id": "st3", "name": "Karen Shopping Centre", "sequence": 3, "location": {"lat": -1.3200, "lng": 36.7100}},
]
STUDENTS = [
    {"id": "s1", "first_name": "Amani", "last_initial": "O", "stop_id": "st1", "uid": "04A1B2C3D4E5F6"},
    {"id": "s2", "first_name": "Baraka", "last_initial": "M", "stop_id": "st2", "uid": "04112233445566"},
    {"id": "s3", "first_name": "Neema", "last_initial": "W", "stop_id": "st3", "uid": "04AABBCCDDEEFF"},
    {"id": "s4", "first_name": "Zawadi", "last_initial": "K", "stop_id": "st3", "uid": None},
]
SCHOOL = {"id": "sch1", "name": "Hillside Academy", "office_phone": "+254700000001"}
PARENT_PHONE = "+254712345678"
OTP = "123456"

state = {
    "devices": {},  # token -> device id
    "access": {},  # access token -> phone
    "refresh": {},  # refresh token -> phone
    "consent": {"s1": "pending", "s2": "active"},  # this guardian's children
    "prefs": {"delay": True, "trip_status": True},
    "trips": {},  # trip id -> trip
    "taps": [],  # accepted taps
    "seen_events": set(),
    "trip_events": {},  # client_event_id -> id (delay, breakdown, emergency)
    "issue_session": str(uuid.uuid4()),  # the office's open card issue session
    "issue_claimed": None,  # device token that claimed it
}
COORDINATORS = {"h1"}

NOTICE = {
    "version": "2026-01",
    "lang": "en",
    "title": "TotoTwende privacy notice",
    "body_markdown": "# TotoTwende privacy notice\n\nThis is the demo notice served by tools/mock_backend.py. "
    "The real notice comes from the school's TotoTwende account.",
    "published_at": "2026-01-05T06:00:00Z",
}


def guardian(phone):
    return {
        "id": "g1",
        "display_name": "Wanjiku Otieno",
        "phone_masked": "+254 7•• ••• 678",
        "language": "en",
        "notification_prefs": state["prefs"],
    }


def child_state(sid, direction):
    taps = [t for t in state["taps"] if t["student_id"] == sid and t["direction"] == direction]
    if not taps:
        running = any(tr["status"] == "active" and tr["direction"] == direction for tr in state["trips"].values())
        ended = any(tr["status"] != "active" and tr["direction"] == direction for tr in state["trips"].values())
        if ended:
            return "no_tap_recorded"
        return "scheduled" if running or direction == "pm" else "scheduled"
    return "boarded" if taps[-1]["kind"] == "board" else "alighted"


def child(sid):
    s = next(x for x in STUDENTS if x["id"] == sid)
    active = state["consent"].get(sid) == "active"
    return {
        "student_id": sid,
        "first_name": s["first_name"],
        "school": SCHOOL,
        "consent_status": state["consent"].get(sid, "pending"),
        "card_status": "active" if s["uid"] else "lost",
        "today": {"am": child_state(sid, "am"), "pm": child_state(sid, "pm")},
        "trip_active": active and any(tr["status"] == "active" for tr in state["trips"].values()),
    }


def history(sid):
    out = []
    for tid, tr in state["trips"].items():
        taps = [t for t in state["taps"] if t["trip_id"] == tid and t["student_id"] == sid]
        out.append({
            "trip_id": tid,
            "date": tr["started_at"][:10],
            "direction": tr["direction"],
            "state": ("boarded" if taps and taps[-1]["kind"] == "board" else "alighted") if taps else "no_tap_recorded",
            "taps": [{"event_id": t["id"], "kind": t["kind"], "at": t["at"], "source": t["source"], "delayed": t["delayed"]} for t in taps],
        })
    # One earlier day so the screen is not empty before the first trip.
    y = (now() - timedelta(days=1)).strftime("%Y-%m-%d")
    out.append({"trip_id": "old-am", "date": y, "direction": "am", "state": "alighted", "taps": [
        {"event_id": "e1", "kind": "board", "at": y + "T04:12:00Z", "source": "nfc", "delayed": False},
        {"event_id": "e2", "kind": "alight", "at": y + "T04:51:00Z", "source": "manual", "delayed": True},
    ]})
    return out


class H(BaseHTTPRequestHandler):
    def log_message(self, fmt, *args):
        sys.stdout.write("%s %s\n" % (self.command, self.path))
        sys.stdout.flush()

    def send(self, code, body=None):
        raw = b"" if body is None else json.dumps(body).encode()
        self.send_response(code)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(raw)))
        self.end_headers()
        self.wfile.write(raw)

    def err(self, code, message, error_code=None):
        body = {"message": message}
        if error_code:
            body["code"] = error_code
        self.send(code, body)

    def body(self):
        n = int(self.headers.get("Content-Length") or 0)
        return json.loads(self.rfile.read(n) or b"{}") if n else {}

    def bearer(self):
        h = self.headers.get("Authorization", "")
        return h[7:] if h.startswith("Bearer ") else None

    def do_GET(self):
        self.route("GET")

    def do_POST(self):
        self.route("POST")

    def do_PUT(self):
        self.route("PUT")

    def route(self, verb):
        u = urlparse(self.path)
        p = u.path
        q = {k: v[0] for k, v in parse_qs(u.query).items()}
        try:
            if p == "/mock/revoke":  # dev switch: every tablet is revoked from now on
                state["revoked"] = True
                return self.send(200, {"revoked": True})
            if p == "/mock/close-issue":  # dev switch: the office closes its card session
                state["issue_session"] = str(uuid.uuid4())
                state["issue_claimed"] = None
                return self.send(200, {"closed": True})
            if p == "/mock/unrevoke":
                state["revoked"] = False
                return self.send(200, {"revoked": False})
            if p.startswith("/api/v1/device/"):
                return self.device(verb, p[len("/api/v1/device/"):], q)
            if p.startswith("/api/v1/parent/"):
                return self.parent(verb, p[len("/api/v1/parent/"):], q)
            self.err(404, "Not found")
        except Exception as e:  # noqa: BLE001 - a demo server should answer, not die
            print("ERROR", e)
            self.err(500, "Mock server error: %s" % e)

    # --- device -------------------------------------------------------------------------
    def device(self, verb, p, q):
        if p == "enrol" and verb == "POST":
            b = self.body()
            if len(b.get("code", "")) != 8:
                return self.err(422, "The enrolment code has 8 characters.", "enrolment_code_invalid")
            token = "dev_" + uuid.uuid4().hex
            state["devices"][token] = "d" + uuid.uuid4().hex[:6]
            return self.send(201, {"token": token, "device_id": state["devices"][token], "tenant_id": "t1"})
        # Any token this mock ever issued is accepted, so restarting it keeps tablets enrolled.
        if state.get("revoked") and (self.bearer() or "").startswith("dev_"):
            return self.err(401, "The school removed this tablet.", "device_revoked")
        if not (self.bearer() or "").startswith("dev_"):
            return self.err(401, "This tablet is not enrolled.", "unauthenticated")
        if p == "config":
            return self.send(200, {
                "server_time": iso(now()), "ping_interval_s": 5, "ping_upload_interval_s": 30,
                "heartbeat_interval_s": 300, "uid_hash_key": KEY, "min_app_version": "0.1.0",
                "settings": {"manual_tap_allowed": True, "duplicate_tap_window_s": 120, "language": "en"},
                "handlers": HANDLERS, "routes": ROUTES, "feature_flags": {},
            })
        if p == "roster":
            route = next((r for r in ROUTES if r["id"] == q.get("route_id")), ROUTES[0])
            return self.send(200, {
                "version": 3, "delta": False, "route": route, "stops": STOPS, "handlers": HANDLERS,
                "students": [{
                    "id": s["id"], "first_name": s["first_name"], "last_initial": s["last_initial"],
                    "stop_id": s["stop_id"], "card_uid_hashes": [uid_hash(s["uid"])] if s["uid"] else [],
                    "trackable": bool(s["uid"]) and state["consent"].get(s["id"], "active") == "active",
                } for s in STUDENTS],
                "removed_student_ids": [], "removed_stop_ids": [],
            })
        if p == "trips" and verb == "POST":
            b = self.body()
            if b.get("pin") != PIN:
                return self.err(401, "Wrong PIN.", "pin_invalid")
            tid = b["client_event_id"]  # contract: trip_id equals the start's client_event_id
            if tid in state["trips"]:
                return self.send(200, {"trip_id": tid, "manifest_version": 3, "server_time": iso(now())})
            for other, tr in state["trips"].items():
                if tr["status"] == "active" and tr["route_id"] == b["route_id"]:
                    return self.send(409, {"message": "A trip is already running on this route.", "code": "trip_already_active", "trip_id": other})
            state["trips"][tid] = {"route_id": b["route_id"], "direction": b["direction"], "status": "active",
                                   "client_event_id": b["client_event_id"], "started_at": b["device_time"]}
            return self.send(201, {"trip_id": tid, "manifest_version": 3, "server_time": iso(now())})
        m = re.fullmatch(r"trips/([^/]+)/end", p)
        if m and verb == "POST":
            tr = state["trips"].get(m.group(1))
            if not tr:
                return self.err(404, "No such trip.", "not_found")
            tr["status"] = "ended"
            return self.send(200, {"trip_id": m.group(1), "status": "ended", "ended_at": iso(now())})
        m = re.fullmatch(r"trips/([^/]+)/events", p)
        if m and verb == "POST":
            b = self.body()
            tr = state["trips"].get(m.group(1))
            if not tr:
                return self.err(404, "No such trip.", "not_found")
            cid = b["client_event_id"]
            if cid in state["trip_events"]:
                return self.send(200, {"status": "duplicate", "id": state["trip_events"][cid]})
            if tr["status"] != "active":
                return self.err(409, "The trip has ended. Call the school office.", "trip_not_active")
            state["trip_events"][cid] = str(uuid.uuid4())
            print("   %s report on trip %s" % (b.get("kind", "").upper(), m.group(1)))
            return self.send(201, {"status": "accepted", "id": state["trip_events"][cid]})
        if p == "card-issue-sessions" and verb == "GET":
            return self.send(200, {"data": [{"id": state["issue_session"], "code": "4821",
                                             "expires_at": iso(now() + timedelta(minutes=10))}]})
        m = re.fullmatch(r"card-issue-sessions/([^/]+)/claims", p)
        if m and verb == "POST":
            b = self.body()
            if m.group(1) != state["issue_session"]:
                return self.err(404, "The office's card issue session has ended. Ask them to open it again.", "issue_session_closed")
            if b.get("handler_id") not in COORDINATORS:
                return self.send(422, {"message": "This handler is not a transport coordinator.", "code": "validation_failed",
                                       "errors": {"handler_id": ["This handler is not a transport coordinator."]}})
            if b.get("pin") != PIN:
                return self.err(401, "Wrong PIN.", "pin_invalid")
            state["issue_claimed"] = self.bearer()
            return self.send(201, {"status": "claimed"})
        if p == "card-reads" and verb == "POST":
            b = self.body()
            if b.get("issue_session_id") != state["issue_session"]:
                return self.err(404, "The office's card issue session has ended. Ask them to open it again.", "issue_session_closed")
            if state["issue_claimed"] != self.bearer():
                return self.err(403, "No coordinator claimed the session on this tablet.", "coordinator_required")
            if not re.fullmatch(r"[0-9A-Fa-f]{8}([0-9A-Fa-f]{6}|[0-9A-Fa-f]{12})?", b.get("uid", "")):
                return self.send(422, {"message": "Invalid UID.", "code": "validation_failed", "errors": {"uid": ["Invalid UID."]}})
            print("   card read for the office: ....%s" % b["uid"][-4:].upper())
            return self.send(202)
        if p == "taps" and verb == "POST":
            results = []
            for t in self.body().get("taps", []):
                cid = t["client_event_id"]
                if cid in state["seen_events"]:
                    results.append({"client_event_id": cid, "status": "duplicate"})
                    continue
                state["seen_events"].add(cid)
                sid = t.get("student_id")
                if not sid and t.get("uid_hash"):
                    sid = next((s["id"] for s in STUDENTS if s["uid"] and uid_hash(s["uid"]) == t["uid_hash"]), None)
                tr = state["trips"].get(t["trip_id"])
                if not sid or not tr:
                    results.append({"client_event_id": cid, "status": "rejected", "server_result": "unknown_card", "reason": "unknown_card"})
                    continue
                prior = [x for x in state["taps"] if x["trip_id"] == t["trip_id"] and x["student_id"] == sid]
                kind = t.get("kind") or ("alight" if prior and prior[-1]["kind"] == "board" else "board")
                delayed = (now() - datetime.fromisoformat(t["device_time"].replace("Z", "+00:00"))).total_seconds() > 120
                tap = {"id": "tap_" + uuid.uuid4().hex[:8], "trip_id": t["trip_id"], "student_id": sid, "kind": kind,
                       "at": t["device_time"], "source": t["source"], "delayed": delayed, "direction": tr["direction"]}
                state["taps"].append(tap)
                results.append({"client_event_id": cid, "status": "accepted", "server_result": "ok", "kind": kind, "tap_id": tap["id"]})
                print("   tap:", sid, kind, t["source"])
            return self.send(200, {"results": results})
        if p == "pings" and verb == "POST":
            b = self.body()
            print("   pings:", len(b.get("pings", [])), "for", b.get("trip_id"))
            return self.send(202)
        if p == "heartbeat" and verb == "POST":
            return self.send(200, {"server_time": iso(now())})
        if p in ("gps-tests", "route-recordings", "field-logs"):
            self.body()
            return self.send(201, {"id": uuid.uuid4().hex, "received_at": iso(now())})
        self.err(404, "Not found")

    # --- parent -------------------------------------------------------------------------
    def tokens(self, phone):
        a, r = "acc_" + uuid.uuid4().hex, "ref_" + uuid.uuid4().hex
        state["access"][a] = phone
        state["refresh"][r] = phone
        return {"access_token": a, "access_token_expires_at": iso(now() + timedelta(minutes=15)),
                "refresh_token": r, "refresh_token_expires_at": iso(now() + timedelta(days=90)),
                "guardian": guardian(phone)}

    def parent(self, verb, p, q):
        if p == "otp/request":
            phone = self.body().get("phone")
            if not re.fullmatch(r"\+[1-9][0-9]{7,14}", phone or ""):
                return self.err(422, "Invalid phone number.", "validation_failed")
            print("   SMS code for", phone, "is", OTP)
            return self.send(202, {"expires_in_s": 300})
        if p == "otp/verify":
            b = self.body()
            if b.get("code") != OTP:
                return self.err(422, "Wrong code.", "otp_invalid")
            return self.send(200, self.tokens(b["phone"]))
        if p == "token/refresh":
            r = self.body().get("refresh_token")
            phone = state["refresh"].pop(r, None)
            if not phone:
                return self.err(401, "Sign in again.", "unauthenticated")
            return self.send(200, self.tokens(phone))
        phone = state["access"].get(self.bearer())
        if not phone:
            return self.err(401, "Sign in again.", "unauthenticated")
        if p in ("logout", "logout-all"):
            state["access"].pop(self.bearer(), None)
            return self.send(204)
        if p == "me":
            return self.send(200, guardian(phone))
        if p == "children":
            sids = list(state["consent"].keys()) if phone == PARENT_PHONE else []
            return self.send(200, {"data": [child(s) for s in sids]})
        m = re.fullmatch(r"children/([^/]+)/live", p)
        if m:
            sid = m.group(1)
            if state["consent"].get(sid) != "active":
                return self.err(404, "Not found.", "not_found")
            trip = next(((tid, tr) for tid, tr in state["trips"].items() if tr["status"] == "active"), None)
            if not trip:
                taps = [t for t in state["taps"] if t["student_id"] == sid]
                last = {"state": "boarded" if taps[-1]["kind"] == "board" else "alighted", "at": taps[-1]["at"]} if taps else None
                return self.send(200, {"trip_active": False, "last": last})
            stop = next(st for st in STOPS if st["id"] == next(s for s in STUDENTS if s["id"] == sid)["stop_id"])
            return self.send(200, {
                "trip_active": True, "trip_id": trip[0], "bus": None,
                "eta": {"stop_id": stop["id"], "stop_name": stop["name"], "eta_at": iso(now() + timedelta(minutes=12)),
                        "confidence": "normal"},
                "child_state": child_state(sid, trip[1]["direction"]),
            })
        m = re.fullmatch(r"children/([^/]+)/history", p)
        if m:
            return self.send(200, {"days": int(q.get("days", 7)), "data": history(m.group(1)), "next_cursor": None})
        if p == "privacy-notice":
            return self.send(200, NOTICE)
        m = re.fullmatch(r"children/([^/]+)/consent", p)
        if m:
            b = self.body()
            if b.get("accept") and b.get("notice_version") != NOTICE["version"]:
                return self.err(409, "A newer notice was published.", "notice_outdated")
            state["consent"][m.group(1)] = "active" if b.get("accept") else "withdrawn"
            return self.send(200, {"student_id": m.group(1), "consent_status": state["consent"][m.group(1)],
                                   "notice_version": NOTICE["version"] if b.get("accept") else None, "at": iso(now())})
        if p == "notification-prefs":
            if verb == "PUT":
                b = self.body()
                state["prefs"].update({k: v for k, v in b.items() if v is not None})
            return self.send(200, state["prefs"])
        self.err(404, "Not found")


if __name__ == "__main__":
    port = int(sys.argv[1]) if len(sys.argv) > 1 else 8090
    print("Mock TotoTwende backend on http://127.0.0.1:%d (emulator: http://10.0.2.2:%d/)" % (port, port))
    ThreadingHTTPServer(("127.0.0.1", port), H).serve_forever()

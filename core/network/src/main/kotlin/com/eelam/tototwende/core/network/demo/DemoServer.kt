package com.eelam.tototwende.core.network.demo

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.UUID
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Server address of the demo. A client built for it never touches the network: [DemoServer]
 * answers every call on the phone, so a demo works anywhere, with no PC and no backend.
 * The `.invalid` domain can never resolve, so nothing leaks out if the interceptor is missed.
 */
const val DEMO_BASE_URL = "https://demo.tototwende.invalid/"

/**
 * A fake TotoTwende backend inside the app, for demos to schools and funders (the Kotlin
 * twin of `tools/mock_backend.py`). It answers the device and parent endpoints with the
 * pinned contract's shapes and made-up data: one school, one route, eight pupils, a parent
 * with two children and a few days of trips.
 *
 * Demo data: parent code 123456 (any phone), enrolment code any 8 characters, handler and
 * coordinator PIN 123456, card issue session code 4821. State is kept in a small file so a demo survives the app being closed; [reset]
 * starts over.
 */
object DemoServer {
    /** Where the demo keeps its state (the app's files dir). Unset: memory only. */
    @Volatile
    var storageDir: File? = null

    /** Delay added to every answer, so the app's loading states show as they would live. */
    @Volatile
    var latencyMs: Long = 350

    const val OTP = "123456"
    const val PIN = "123456"
    const val ENROLMENT_CODE = "DEMO2026"
    const val PHONE = "0712 345 678"
    const val ISSUE_CODE = "4821"
    const val ISSUE_SESSION_ID = "0193a6f0-0000-7000-8000-00000000c4d1"

    private const val KEY = "demo-key"
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val jsonType = "application/json".toMediaType()
    private val zone: ZoneId get() = ZoneId.systemDefault()
    private val lock = Any()
    private var loaded: State? = null

    val interceptor = Interceptor { chain -> answer(chain.request()) }

    /** Erases the demo's state; the next call starts from the seeded day again. */
    fun reset(): Unit = synchronized(lock) {
        loaded = null
        file()?.delete()
    }

    // ------------------------------------------------------------------ data

    private data class Student(val id: String, val first: String, val initial: String, val stop: String, val uid: String?)

    private val handlers = listOf("h1" to "Mary W.", "h2" to "John K.")
    private val routes = listOf(
        Triple("r1", "Route 1 · Ngong Road", "am"),
        Triple("r2", "Route 1 · Ngong Road (home)", "pm"),
    )
    private val stops = listOf(
        Triple("st1", "Adams Arcade", -1.3005 to 36.7790),
        Triple("st2", "Junction Mall", -1.2990 to 36.7620),
        Triple("st3", "Karen Shopping Centre", -1.3200 to 36.7100),
    )
    private val students = listOf(
        Student("s1", "Amani", "O", "st1", "04A1B2C3D4E5F6"),
        Student("s2", "Baraka", "M", "st2", "04112233445566"),
        Student("s3", "Neema", "W", "st3", "04AABBCCDDEEFF"),
        Student("s4", "Zawadi", "K", "st3", null),
        Student("s5", "Imani", "N", "st1", "04C0FFEE000001"),
        Student("s6", "Juma", "A", "st2", "04C0FFEE000002"),
        Student("s7", "Wairimu", "G", "st2", "04C0FFEE000003"),
        Student("s8", "Kipchoge", "R", "st3", "04C0FFEE000004"),
    )

    /** The demo parent's children. */
    private val myChildren = listOf("s1", "s2")

    @Serializable
    private data class Trip(val id: String, val routeId: String, val direction: String, var status: String, val startedAt: String)

    @Serializable
    private data class Tap(
        val id: String,
        val tripId: String,
        val studentId: String,
        val kind: String,
        val at: String,
        val source: String,
        val delayed: Boolean,
    )

    @Serializable
    private data class State(
        val consent: MutableMap<String, String> = mutableMapOf(),
        val prefs: MutableMap<String, Boolean> = mutableMapOf("delay" to true, "trip_status" to true),
        val trips: MutableList<Trip> = mutableListOf(),
        val taps: MutableList<Tap> = mutableListOf(),
        val seen: MutableSet<String> = mutableSetOf(),
        val access: MutableSet<String> = mutableSetOf(),
        val refresh: MutableSet<String> = mutableSetOf(),
        val devices: MutableSet<String> = mutableSetOf(),
        /** Delay, breakdown and emergency reports by client_event_id → stored id. */
        val events: MutableMap<String, String> = mutableMapOf(),
        /** Card issue: claimed by a coordinator on this tablet. */
        var issueClaimed: Boolean = false,
        var issueCards: Int = 0,
    )

    private fun file(): File? = storageDir?.let { File(it, "demo_server.json") }

    private fun state(): State {
        loaded?.let { return it }
        val restored = file()?.takeIf { it.isFile }?.let { runCatching { json.decodeFromString<State>(it.readText()) }.getOrNull() }
        return (restored ?: seed()).also { loaded = it }
    }

    private fun save() {
        val f = file() ?: return
        runCatching { f.writeText(json.encodeToString(State.serializer(), state())) }
    }

    /**
     * A believable start: this morning's trip already done (Amani by card, Baraka with a
     * manual tap at school), and the four school days before it, one with a missed tap.
     */
    private fun seed(): State {
        val s = State()
        myChildren.forEach { s.consent[it] = "pending" }
        val now = Instant.now()
        fun trip(id: String, direction: String, start: Instant, status: String = "ended") =
            Trip(id, if (direction == "am") "r1" else "r2", direction, status, iso(start)).also { s.trips += it }
        fun tap(trip: Trip, sid: String, kind: String, at: Instant, source: String = "nfc", delayed: Boolean = false) {
            s.taps += Tap("tap_" + short(), trip.id, sid, kind, iso(at), source, delayed)
        }
        // This morning: the usual school run once it is over, otherwise relative to now so a
        // demo given early still shows a finished trip. Never before midnight (it would land on
        // yesterday and today would look empty) and never a tap in the future.
        val usual = LocalDate.now(zone).atTime(6, 40).atZone(zone).toInstant()
        val dayStart = LocalDate.now(zone).atStartOfDay(zone).toInstant()
        val start = if (now.isAfter(usual.plus(60, ChronoUnit.MINUTES))) usual else maxOf(now.minus(60, ChronoUnit.MINUTES), dayStart)
        val am = trip("demo-am-0", "am", start)
        tap(am, "s1", "board", start.plus(10, ChronoUnit.MINUTES).coerceAtMost(now))
        tap(am, "s2", "board", start.plus(18, ChronoUnit.MINUTES).coerceAtMost(now))
        tap(am, "s1", "alight", start.plus(48, ChronoUnit.MINUTES).coerceAtMost(now))
        tap(am, "s2", "alight", start.plus(50, ChronoUnit.MINUTES).coerceAtMost(now), source = "manual")
        // The school days before.
        var day = LocalDate.now(zone)
        var back = 0
        while (back < 4) {
            day = day.minusDays(1)
            if (day.dayOfWeek.value >= 6) continue
            back++
            val morning = day.atTime(6, 40).atZone(zone).toInstant()
            val afternoon = day.atTime(15, 50).atZone(zone).toInstant()
            val tAm = trip("demo-am-$back", "am", morning)
            val tPm = trip("demo-pm-$back", "pm", afternoon)
            listOf("s1" to 0L, "s2" to 8L).forEach { (sid, offset) ->
                tap(tAm, sid, "board", morning.plus(10 + offset, ChronoUnit.MINUTES))
                tap(tAm, sid, "alight", morning.plus(48, ChronoUnit.MINUTES))
                // Day 2: Baraka's afternoon card tap was missed (no tap recorded).
                if (!(back == 2 && sid == "s2")) {
                    tap(tPm, sid, "board", afternoon.plus(5, ChronoUnit.MINUTES))
                    tap(tPm, sid, "alight", afternoon.plus(34 + offset, ChronoUnit.MINUTES), delayed = back == 3 && sid == "s1")
                }
            }
        }
        return s
    }

    // ------------------------------------------------------------------ routing

    private fun answer(request: Request): Response {
        if (latencyMs > 0) Thread.sleep(latencyMs)
        val path = request.url.encodedPath
        val query = request.url.queryParameterNames.associateWith { request.url.queryParameter(it).orEmpty() }
        val body = request.body?.let { b ->
            Buffer().also { b.writeTo(it) }.readUtf8().takeIf { it.isNotBlank() }?.let { runCatching { json.parseToJsonElement(it).jsonObject }.getOrNull() }
        } ?: JsonObject(emptyMap())
        val bearer = request.header("Authorization")?.removePrefix("Bearer ")
        val (code, out) = synchronized(lock) {
            try {
                when {
                    path.startsWith("/api/v1/device/") -> device(request.method, path.removePrefix("/api/v1/device/"), query, body, bearer)
                    path.startsWith("/api/v1/parent/") -> parent(request.method, path.removePrefix("/api/v1/parent/"), query, body, bearer)
                    else -> err(404, "Not found")
                }.also { save() }
            } catch (e: Exception) {
                err(500, "Demo server error: ${e.message}")
            }
        }
        val raw = out?.toString().orEmpty()
        return Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message(if (code < 400) "OK" else "Error")
            .body(raw.toResponseBody(jsonType))
            .build()
    }

    private fun err(code: Int, message: String, errorCode: String? = null): Pair<Int, JsonElement?> =
        code to buildJsonObject {
            put("message", message)
            errorCode?.let { put("code", it) }
        }

    private fun ok(code: Int, body: JsonElement?): Pair<Int, JsonElement?> = code to body

    // ------------------------------------------------------------------ device

    private fun device(verb: String, p: String, q: Map<String, String>, b: JsonObject, bearer: String?): Pair<Int, JsonElement?> {
        val s = state()
        if (p == "enrol" && verb == "POST") {
            if (b.str("code").length != 8) return err(422, "The enrolment code has 8 characters.", "enrolment_code_invalid")
            val token = "demo_dev_" + short()
            s.devices += token
            return ok(
                201,
                buildJsonObject {
                    put("token", token)
                    put("device_id", "d" + short().take(6))
                    put("tenant_id", "t1")
                },
            )
        }
        if (bearer == null || !bearer.startsWith("demo_dev_")) return err(401, "This tablet is not enrolled.", "unauthenticated")
        return when {
            p == "config" -> ok(
                200,
                buildJsonObject {
                    put("server_time", iso(Instant.now()))
                    put("ping_interval_s", 5)
                    put("ping_upload_interval_s", 30)
                    put("heartbeat_interval_s", 300)
                    put("uid_hash_key", KEY)
                    put("min_app_version", "0.1.0")
                    put(
                        "settings",
                        buildJsonObject {
                            put("manual_tap_allowed", true)
                            put("duplicate_tap_window_s", 120)
                            put("language", "en")
                        },
                    )
                    put("handlers", handlersJson())
                    put(
                        "routes",
                        buildJsonArray {
                            routes.forEach { (id, name, dir) -> add(buildJsonObject { put("id", id); put("name", name); put("direction", dir) }) }
                        },
                    )
                    put("feature_flags", JsonObject(emptyMap()))
                },
            )
            p == "roster" -> {
                val route = routes.firstOrNull { it.first == q["route_id"] } ?: routes.first()
                ok(
                    200,
                    buildJsonObject {
                        put("version", 3)
                        put("delta", false)
                        put("route", buildJsonObject { put("id", route.first); put("name", route.second); put("direction", route.third) })
                        put(
                            "stops",
                            buildJsonArray {
                                stops.forEachIndexed { i, (id, name, ll) ->
                                    add(
                                        buildJsonObject {
                                            put("id", id); put("name", name); put("sequence", i + 1)
                                            put("location", buildJsonObject { put("lat", ll.first); put("lng", ll.second) })
                                        },
                                    )
                                }
                            },
                        )
                        put("handlers", handlersJson())
                        put(
                            "students",
                            buildJsonArray {
                                students.forEach { st ->
                                    add(
                                        buildJsonObject {
                                            put("id", st.id); put("first_name", st.first); put("last_initial", st.initial); put("stop_id", st.stop)
                                            put("card_uid_hashes", buildJsonArray { st.uid?.let { add(JsonPrimitive(uidHash(it))) } })
                                            put("trackable", st.uid != null && (s.consent[st.id] ?: "active") == "active")
                                        },
                                    )
                                }
                            },
                        )
                        put("removed_student_ids", JsonArray(emptyList()))
                        put("removed_stop_ids", JsonArray(emptyList()))
                    },
                )
            }
            p == "trips" && verb == "POST" -> {
                if (b.str("pin") != PIN) return err(401, "Wrong PIN.", "pin_invalid")
                val id = b.str("client_event_id")
                val started = buildJsonObject { put("trip_id", id); put("manifest_version", 3); put("server_time", iso(Instant.now())) }
                if (s.trips.any { it.id == id }) return ok(200, started)
                s.trips.firstOrNull { it.status == "active" && it.routeId == b.str("route_id") }?.let { other ->
                    return ok(
                        409,
                        buildJsonObject {
                            put("message", "A trip is already running on this route.")
                            put("code", "trip_already_active")
                            put("trip_id", other.id)
                        },
                    )
                }
                s.trips += Trip(id, b.str("route_id"), b.str("direction"), "active", b.str("device_time").ifBlank { iso(Instant.now()) })
                ok(201, started)
            }
            p.matches(Regex("trips/[^/]+/end")) && verb == "POST" -> {
                val id = p.split("/")[1]
                val trip = s.trips.firstOrNull { it.id == id } ?: return err(404, "No such trip.", "not_found")
                trip.status = "ended"
                ok(200, buildJsonObject { put("trip_id", id); put("status", "ended"); put("ended_at", iso(Instant.now())) })
            }
            p.matches(Regex("trips/[^/]+/events")) && verb == "POST" -> {
                val trip = s.trips.firstOrNull { it.id == p.split("/")[1] } ?: return err(404, "No such trip.", "not_found")
                val cid = b.str("client_event_id")
                s.events[cid]?.let { id -> return ok(200, buildJsonObject { put("status", "duplicate"); put("id", id) }) }
                if (trip.status != "active") return err(409, "The trip has ended. Call the school office.", "trip_not_active")
                val id = UUID.randomUUID().toString()
                s.events[cid] = id
                ok(201, buildJsonObject { put("status", "accepted"); put("id", id) })
            }
            p == "card-issue-sessions" && verb == "GET" -> ok(
                200,
                buildJsonObject {
                    put(
                        "data",
                        buildJsonArray {
                            add(
                                buildJsonObject {
                                    put("id", ISSUE_SESSION_ID)
                                    put("code", ISSUE_CODE)
                                    put("expires_at", iso(Instant.now().plus(10, ChronoUnit.MINUTES)))
                                },
                            )
                        },
                    )
                },
            )
            p == "card-issue-sessions/$ISSUE_SESSION_ID/claims" && verb == "POST" -> {
                if (handlers.none { it.first == b.str("handler_id") }) return err(422, "Not a transport coordinator.", "validation_failed")
                if (b.str("pin") != PIN) return err(401, "Wrong PIN.", "pin_invalid")
                s.issueClaimed = true
                ok(201, buildJsonObject { put("status", "claimed") })
            }
            p.startsWith("card-issue-sessions/") -> err(404, "The office's card issue session has ended.", "issue_session_closed")
            p == "card-reads" && verb == "POST" -> when {
                b.str("issue_session_id") != ISSUE_SESSION_ID -> err(404, "The office's card issue session has ended.", "issue_session_closed")
                !s.issueClaimed -> err(403, "No coordinator claimed the session on this tablet.")
                else -> {
                    s.issueCards++
                    ok(202, null)
                }
            }
            p == "taps" && verb == "POST" -> ok(
                200,
                buildJsonObject {
                    put("results", buildJsonArray { b["taps"]?.jsonArray?.forEach { add(tap(s, it.jsonObject)) } })
                },
            )
            p == "pings" && verb == "POST" -> ok(202, null)
            p == "heartbeat" && verb == "POST" -> ok(200, buildJsonObject { put("server_time", iso(Instant.now())) })
            p in setOf("gps-tests", "route-recordings", "field-logs") && verb == "POST" ->
                ok(201, buildJsonObject { put("id", short()); put("received_at", iso(Instant.now())) })
            else -> err(404, "Not found")
        }
    }

    private fun tap(s: State, t: JsonObject): JsonElement {
        val cid = t.str("client_event_id")
        if (!s.seen.add(cid)) return buildJsonObject { put("client_event_id", cid); put("status", "duplicate") }
        val hash = t.str("uid_hash")
        val sid = t.str("student_id").ifBlank { students.firstOrNull { it.uid != null && uidHash(it.uid) == hash }?.id.orEmpty() }
        val trip = s.trips.firstOrNull { it.id == t.str("trip_id") }
        if (sid.isBlank() || trip == null) {
            return buildJsonObject {
                put("client_event_id", cid); put("status", "rejected"); put("server_result", "unknown_card"); put("reason", "unknown_card")
            }
        }
        if ((s.consent[sid] ?: "active") != "active") {
            return buildJsonObject { put("client_event_id", cid); put("status", "accepted"); put("server_result", "no_consent") }
        }
        val prior = s.taps.lastOrNull { it.tripId == trip.id && it.studentId == sid }
        val kind = t.str("kind").ifBlank { if (prior?.kind == "board") "alight" else "board" }
        val at = t.str("device_time").ifBlank { iso(Instant.now()) }
        val delayed = runCatching { Instant.parse(at).isBefore(Instant.now().minusSeconds(120)) }.getOrDefault(false)
        val stored = Tap("tap_" + short(), trip.id, sid, kind, at, t.str("source").ifBlank { "nfc" }, delayed)
        s.taps += stored
        return buildJsonObject {
            put("client_event_id", cid); put("status", "accepted"); put("server_result", "ok"); put("kind", kind); put("tap_id", stored.id)
        }
    }

    private fun handlersJson() = buildJsonArray {
        handlers.forEach { (id, name) -> add(buildJsonObject { put("id", id); put("name", name) }) }
    }

    // ------------------------------------------------------------------ parent

    private fun parent(verb: String, p: String, q: Map<String, String>, b: JsonObject, bearer: String?): Pair<Int, JsonElement?> {
        val s = state()
        when (p) {
            "otp/request" -> {
                if (!b.str("phone").matches(Regex("^[+][1-9][0-9]{7,14}$"))) return err(422, "Invalid phone number.", "validation_failed")
                return ok(202, buildJsonObject { put("expires_in_s", 300) })
            }
            "otp/verify" -> {
                if (b.str("code") != OTP) return err(422, "Wrong code.", "otp_invalid")
                return ok(200, tokens(s))
            }
            "token/refresh" -> {
                if (!s.refresh.remove(b.str("refresh_token"))) return err(401, "Sign in again.", "unauthenticated")
                return ok(200, tokens(s))
            }
        }
        if (bearer == null || bearer !in s.access) return err(401, "Sign in again.", "unauthenticated")
        val history = Regex("children/([^/]+)/history").matchEntire(p)
        val consent = Regex("children/([^/]+)/consent").matchEntire(p)
        val live = Regex("children/([^/]+)/live").matchEntire(p)
        return when {
            live != null -> {
                val sid = live.groupValues[1]
                if (sid !in myChildren || s.consent[sid] != "active") return err(404, "Not found.", "not_found")
                ok(200, liveOf(s, sid))
            }
            p == "logout" || p == "logout-all" -> {
                s.access.remove(bearer)
                ok(204, null)
            }
            p == "me" -> ok(200, guardian(s))
            p == "children" -> ok(200, buildJsonObject { put("data", buildJsonArray { myChildren.forEach { add(child(s, it)) } }) })
            history != null -> ok(
                200,
                buildJsonObject {
                    put("days", q["days"]?.toIntOrNull() ?: 7)
                    put("data", historyOf(s, history.groupValues[1]))
                    put("next_cursor", JsonNull)
                },
            )
            p == "privacy-notice" -> ok(
                200,
                buildJsonObject {
                    put("version", "2026-01")
                    put("lang", "en")
                    put("title", "TotoTwende privacy notice")
                    put(
                        "body_markdown",
                        "# TotoTwende privacy notice\n\nThis is a demo. The real notice comes from the school's " +
                            "TotoTwende account and is shown here before a parent says yes.",
                    )
                    put("published_at", "2026-01-05T06:00:00Z")
                },
            )
            consent != null -> {
                val sid = consent.groupValues[1]
                val accept = b["accept"]?.jsonPrimitive?.booleanOrNull == true
                if (accept && b.str("notice_version") != "2026-01") return err(409, "A newer notice was published.", "notice_outdated")
                s.consent[sid] = if (accept) "active" else "withdrawn"
                ok(
                    200,
                    buildJsonObject {
                        put("student_id", sid)
                        put("consent_status", s.consent[sid])
                        if (accept) put("notice_version", "2026-01") else put("notice_version", JsonNull)
                        put("at", iso(Instant.now()))
                    },
                )
            }
            p == "notification-prefs" -> {
                if (verb == "PUT") b.forEach { (k, v) -> (v as? JsonPrimitive)?.booleanOrNull?.let { s.prefs[k] = it } }
                ok(200, prefsJson(s))
            }
            else -> err(404, "Not found")
        }
    }

    private fun tokens(s: State): JsonObject {
        val access = "demo_acc_" + short()
        val refresh = "demo_ref_" + short()
        s.access += access
        s.refresh += refresh
        val now = Instant.now()
        return buildJsonObject {
            put("access_token", access)
            put("access_token_expires_at", iso(now.plus(15, ChronoUnit.MINUTES)))
            put("refresh_token", refresh)
            put("refresh_token_expires_at", iso(now.plus(90, ChronoUnit.DAYS)))
            put("guardian", guardian(s))
        }
    }

    private fun guardian(s: State) = buildJsonObject {
        put("id", "g1")
        put("display_name", "Wanjiku Otieno")
        put("phone_masked", "+254 7•• ••• 678")
        put("language", "en")
        put("notification_prefs", prefsJson(s))
    }

    private fun prefsJson(s: State) = buildJsonObject { s.prefs.forEach { (k, v) -> put(k, v) } }

    private fun child(s: State, sid: String): JsonObject {
        val st = students.first { it.id == sid }
        val consented = s.consent[sid] == "active"
        return buildJsonObject {
            put("student_id", sid)
            put("first_name", st.first)
            put("school", buildJsonObject { put("id", "sch1"); put("name", "Hillside Academy"); put("office_phone", "+254700000001") })
            put("consent_status", s.consent[sid] ?: "pending")
            put("card_status", if (st.uid != null) "active" else "lost")
            put("today", buildJsonObject { put("am", todayState(s, sid, "am")); put("pm", todayState(s, sid, "pm")) })
            put("trip_active", consented && s.trips.any { it.status == "active" })
        }
    }

    /** The ETA is made up: about 12 minutes to the child's stop while a trip runs. */
    private fun liveOf(s: State, sid: String): JsonObject {
        val trip = s.trips.lastOrNull { it.status == "active" }
        val stop = stops.first { it.first == students.first { st -> st.id == sid }.stop }
        if (trip == null) {
            val last = s.taps.lastOrNull { it.studentId == sid }
            return buildJsonObject {
                put("trip_active", false)
                put(
                    "last",
                    last?.let {
                        buildJsonObject {
                            put("state", if (it.kind == "board") "boarded" else "alighted")
                            put("at", it.at)
                        }
                    } ?: JsonNull,
                )
            }
        }
        return buildJsonObject {
            put("trip_active", true)
            put("trip_id", trip.id)
            put("bus", JsonNull)
            put(
                "eta",
                buildJsonObject {
                    put("stop_id", stop.first)
                    put("stop_name", stop.second)
                    put("eta_at", iso(Instant.now().plus(12, ChronoUnit.MINUTES)))
                    put("confidence", "normal")
                },
            )
            put("child_state", todayState(s, sid, trip.direction))
        }
    }

    private fun isToday(trip: Trip) = runCatching { Instant.parse(trip.startedAt).atZone(zone).toLocalDate() == LocalDate.now(zone) }.getOrDefault(false)

    private fun todayState(s: State, sid: String, direction: String): String {
        val trips = s.trips.filter { it.direction == direction && isToday(it) }
        val last = s.taps.lastOrNull { tap -> tap.studentId == sid && trips.any { it.id == tap.tripId } }
        return when {
            last != null -> if (last.kind == "board") "boarded" else "alighted"
            trips.any { it.status != "active" } -> "no_tap_recorded"
            else -> "scheduled"
        }
    }

    private fun historyOf(s: State, sid: String): JsonArray = buildJsonArray {
        s.trips.sortedByDescending { it.startedAt }.forEach { trip ->
            val taps = s.taps.filter { it.tripId == trip.id && it.studentId == sid }
            val date = runCatching { Instant.parse(trip.startedAt).atZone(zone).toLocalDate().toString() }.getOrDefault(trip.startedAt.take(10))
            add(
                buildJsonObject {
                    put("trip_id", trip.id)
                    put("date", date)
                    put("direction", trip.direction)
                    put("state", taps.lastOrNull()?.let { if (it.kind == "board") "boarded" else "alighted" } ?: "no_tap_recorded")
                    put(
                        "taps",
                        buildJsonArray {
                            taps.forEach { t ->
                                add(
                                    buildJsonObject {
                                        put("event_id", t.id); put("kind", t.kind); put("at", t.at); put("source", t.source); put("delayed", t.delayed)
                                    },
                                )
                            }
                        },
                    )
                },
            )
        }
    }

    // ------------------------------------------------------------------ helpers

    private fun JsonObject.str(key: String): String = (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty()

    private fun Instant.coerceAtMost(max: Instant): Instant = if (isAfter(max)) max else this

    private fun iso(t: Instant): String = t.truncatedTo(ChronoUnit.SECONDS).toString()

    private fun short(): String = UUID.randomUUID().toString().replace("-", "")

    private fun uidHash(uid: String): String {
        val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(KEY.toByteArray(), "HmacSHA256")) }
        return mac.doFinal(uid.uppercase().toByteArray()).joinToString("") { "%02x".format(it) }
    }
}

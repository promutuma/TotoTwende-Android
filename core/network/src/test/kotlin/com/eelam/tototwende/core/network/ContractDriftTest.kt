package com.eelam.tototwende.core.network

import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.StructureKind
import kotlinx.serialization.descriptors.elementNames
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.yaml.snakeyaml.LoaderOptions
import org.yaml.snakeyaml.Yaml
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query
import java.io.File
import java.lang.reflect.Method
import java.security.MessageDigest

/**
 * Fails when the app's API models drift from the pinned tototwende-web contract
 * (contracts/openapi/api-v1.yaml, pinned by contracts/contract.lock). Moving the pin is
 * its own PR: `./gradlew pinContract test`, then fix what this test reports.
 *
 * Checks: the pinned file is unedited; every call in [DeviceService] and [ParentService]
 * exists with the same verb, is implemented, uses only path and query parameters the
 * contract has, and takes/returns the schema the app uses; every field the app sends
 * or reads exists in its schema (followed property by property, so inline objects are
 * checked too), and required fields are always present; the app's enum values and
 * limits match the contract's.
 */
@Suppress("UNCHECKED_CAST")
class ContractDriftTest {
    private val contractsDir = File(
        System.getProperty("tototwende.contractsDir")
            ?: error("tototwende.contractsDir not set (core/network/build.gradle.kts)"),
    )
    private val lock: Map<String, String> = File(contractsDir, "contract.lock").readLines()
        .filter { it.isNotBlank() && !it.startsWith("#") }
        .associate { it.substringBefore('=').trim() to it.substringAfter('=').trim() }
    private val specFile = File(contractsDir, lock.getValue("file"))
    private val spec: Map<String, Any?> =
        Yaml(LoaderOptions().apply { codePointLimit = 20 * 1024 * 1024 }).load(specFile.readText())
    private val components = spec["components"] as Map<String, Any?>
    private val schemas = components["schemas"] as Map<String, Map<String, Any?>>
    private val sharedParameters = components["parameters"] as Map<String, Map<String, Any?>>

    /** Every service call: contract path → request body, success status, response body (null = none or not read). */
    private data class Endpoint(val path: String, val request: KSerializer<*>?, val status: String, val response: KSerializer<*>?)

    private val endpoints = mapOf(
        // bus mode
        "enrol" to Endpoint("/device/enrol", EnrolRequest.serializer(), "201", EnrolResponse.serializer()),
        "config" to Endpoint("/device/config", null, "200", DeviceConfig.serializer()),
        "roster" to Endpoint("/device/roster", null, "200", Roster.serializer()),
        "startTrip" to Endpoint("/device/trips", StartTripRequest.serializer(), "201", StartTripResponse.serializer()),
        "endTrip" to Endpoint("/device/trips/{trip_id}/end", EndTripRequest.serializer(), "200", EndTripResponse.serializer()),
        "taps" to Endpoint("/device/taps", TapBatch.serializer(), "200", TapBatchResult.serializer()),
        "pings" to Endpoint("/device/pings", PingBatch.serializer(), "204", null),
        "heartbeat" to Endpoint("/device/heartbeat", Heartbeat.serializer(), "204", null),
        "tripEvent" to Endpoint("/device/trips/{trip_id}/events", TripEventRequest.serializer(), "201", IngestAck.serializer()),
        "cardIssueSessions" to Endpoint("/device/card-issue-sessions", null, "200", CardIssueSessionList.serializer()),
        "claimCardIssueSession" to Endpoint(
            "/device/card-issue-sessions/{session_id}/claims",
            CardIssueClaimRequest.serializer(),
            "201",
            CardIssueClaim.serializer(),
        ),
        "cardRead" to Endpoint("/device/card-reads", CardReadRequest.serializer(), "202", null),
        // field-test kit
        "gpsTest" to Endpoint("/device/gps-tests", GpsTestRequest.serializer(), "201", null),
        "routeRecording" to Endpoint("/device/route-recordings", RouteRecordingRequest.serializer(), "201", null),
        "fieldLog" to Endpoint("/device/field-logs", FieldLogRequest.serializer(), "201", null),
        // parent mode
        "otpRequest" to Endpoint("/parent/otp/request", OtpRequest.serializer(), "202", OtpRequested.serializer()),
        "otpVerify" to Endpoint("/parent/otp/verify", OtpVerifyRequest.serializer(), "200", ParentTokens.serializer()),
        "refresh" to Endpoint("/parent/token/refresh", RefreshRequest.serializer(), "200", ParentTokens.serializer()),
        "logout" to Endpoint("/parent/logout", null, "204", null),
        "logoutAll" to Endpoint("/parent/logout-all", null, "204", null),
        "me" to Endpoint("/parent/me", null, "200", Guardian.serializer()),
        "children" to Endpoint("/parent/children", null, "200", ChildList.serializer()),
        "history" to Endpoint("/parent/children/{student_id}/history", null, "200", ChildHistory.serializer()),
        "live" to Endpoint("/parent/children/{student_id}/live", null, "200", ChildLive.serializer()),
        "privacyNotice" to Endpoint("/parent/privacy-notice", null, "200", PrivacyNotice.serializer()),
        "consent" to Endpoint("/parent/children/{student_id}/consent", ConsentRequest.serializer(), "200", ConsentState.serializer()),
        "notificationPrefs" to Endpoint("/parent/notification-prefs", null, "200", NotificationPrefs.serializer()),
        "updateNotificationPrefs" to Endpoint(
            "/parent/notification-prefs",
            NotificationPrefs.serializer(),
            "200",
            NotificationPrefs.serializer(),
        ),
    )

    private data class Call(val method: Method, val verb: String, val path: String)

    private val calls: List<Call> = listOf(DeviceService::class.java, ParentService::class.java).flatMap { service ->
        service.declaredMethods.mapNotNull { m ->
            m.getAnnotation(POST::class.java)?.let { Call(m, "post", it.value) }
                ?: m.getAnnotation(GET::class.java)?.let { Call(m, "get", it.value) }
                ?: m.getAnnotation(PUT::class.java)?.let { Call(m, "put", it.value) }
        }
    }

    @Test
    fun `pinned contract is unedited`() {
        val sha = MessageDigest.getInstance("SHA-256").digest(specFile.readBytes()).joinToString("") { "%02x".format(it) }
        assertEquals(
            "contracts/${lock["file"]} differs from contract.lock. Never edit it by hand: ./gradlew pinContract",
            lock["sha256"],
            sha,
        )
        val info = spec["info"] as Map<String, Any?>
        assertEquals("contract.lock version", lock["version"], info["version"].toString())
    }

    @Test
    fun `every endpoint the app calls is in the contract with the same bodies`() {
        val serverPath = ((spec["servers"] as List<Map<String, Any?>>).first()["url"] as String)
            .substringAfter("://").substringAfter('/').let { "/$it" }
        val paths = spec["paths"] as Map<String, Map<String, Any?>>
        assertTrue("no service calls found", calls.size > 10)

        for ((method, verb, appPath) in calls) {
            val name = method.name
            val endpoint = endpoints[name] ?: fail("$name is not listed in ContractDriftTest.endpoints") as Nothing
            assertEquals("$name: path", "${serverPath.trim('/')}${endpoint.path}", appPath)

            val pathItem = paths[endpoint.path] ?: fail("${endpoint.path} is not in the contract") as Nothing
            val operation = pathItem[verb] as Map<String, Any?>?
                ?: fail("${verb.uppercase()} ${endpoint.path} is not in the contract") as Nothing
            val label = "${verb.uppercase()} ${endpoint.path}"
            assertEquals("$label: x-status", "implemented", operation["x-status"])

            // Parameters: every @Path and @Query the app sends must be declared.
            val declared = (operation["parameters"] as List<Map<String, Any?>>?).orEmpty().map(::resolveParameter) +
                (pathItem["parameters"] as List<Map<String, Any?>>?).orEmpty().map(::resolveParameter)
            method.parameterAnnotations.flatMap { it.toList() }.forEach { a ->
                val (where, param) = when (a) {
                    is Path -> "path" to a.value
                    is Query -> "query" to a.value
                    else -> return@forEach
                }
                assertTrue(
                    "$label: $where parameter $param is not in the contract",
                    declared.any { it["in"] == where && it["name"] == param },
                )
            }

            // Request body.
            val bodyIndex = method.parameterAnnotations.indexOfFirst { list -> list.any { it is Body } }
            val requestSchema = (operation["requestBody"] as Map<String, Any?>?)?.let(::jsonSchema)
            if (endpoint.request == null) {
                assertEquals("$name: sends a body the table does not list", -1, bodyIndex)
                assertEquals("$label: the contract expects a request body", null, requestSchema)
            } else {
                assertTrue("$name: no @Body parameter", bodyIndex >= 0)
                requestSchema ?: fail("$label: the contract has no request body") as Nothing
                assertEquals("$name: Kotlin body type", endpoint.request.descriptor.className, method.parameterTypes[bodyIndex].simpleName)
                (requestSchema["\$ref"] as String?)?.let {
                    assertEquals("$label: request schema", it.substringAfterLast('/'), endpoint.request.descriptor.className)
                }
            }

            // Success response.
            val responses = operation["responses"] as Map<Any, Map<String, Any?>>
            val success = responses.entries.firstOrNull { it.key.toString() == endpoint.status }?.value?.let(::resolveResponse)
                ?: fail("$label: no ${endpoint.status} response") as Nothing
            endpoint.response?.let { serializer ->
                val schema = jsonSchema(success) ?: fail("$label: the ${endpoint.status} response has no body") as Nothing
                (schema["\$ref"] as String?)?.let {
                    assertEquals("$label: response schema", it.substringAfterLast('/'), serializer.descriptor.className)
                }
            }
        }
        assertEquals("endpoints listed but not called", endpoints.keys, calls.map { it.method.name }.toSet())
    }

    @Test
    fun `request fields exist in the contract and required ones are always sent`() {
        val problems = mutableListOf<String>()
        for ((method, verb, _) in calls) {
            val endpoint = endpoints[method.name] ?: continue
            val serializer = endpoint.request ?: continue
            val operation = operation(endpoint.path, verb)
            val schema = jsonSchema(operation["requestBody"] as Map<String, Any?>) ?: continue
            walk(serializer.descriptor, schema, serializer.descriptor.className, request = true, problems)
        }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    @Test
    fun `response fields the app reads exist and are required`() {
        val problems = mutableListOf<String>()
        for ((method, verb, _) in calls) {
            val endpoint = endpoints[method.name] ?: continue
            val serializer = endpoint.response ?: continue
            val responses = operation(endpoint.path, verb)["responses"] as Map<Any, Map<String, Any?>>
            val schema = jsonSchema(resolveResponse(responses.entries.first { it.key.toString() == endpoint.status }.value)) ?: continue
            walk(serializer.descriptor, schema, serializer.descriptor.className, request = false, problems)
        }
        // The 409 body of POST /device/trips.
        walk(TripConflictError.serializer().descriptor, schemas.getValue("TripConflictError"), "TripConflictError", request = false, problems)
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    @Test
    fun `error bodies the app reads match Error and ValidationErrorBody`() {
        val readable = propertiesOf(schemas.getValue("Error")).keys + propertiesOf(schemas.getValue("ValidationErrorBody")).keys
        val missing = ApiError.serializer().descriptor.elementNames.toSet() - readable
        assertTrue("ApiError reads fields no error schema has: $missing", missing.isEmpty())
        val codes = enumOf(schemas.getValue("ErrorCode"))
        val unknown = ErrorCodes.USED - codes
        assertTrue("ErrorCodes not in the contract's ErrorCode: $unknown", unknown.isEmpty())
    }

    @Test
    fun `enum values the app sends are in the contract`() {
        assertEquals("Direction", RouteRecordingRequest.DIRECTIONS, enumOf(schemas.getValue("Direction")))
        val kinds = enumOf(property("FieldLogRequest", "kind"))
        assertTrue("FieldLogRequest.kind $kinds", setOf(FieldLogRequest.KIND_NFC_READ, FieldLogRequest.KIND_CONNECTIVITY).all { it in kinds })
        val networks = enumOf(property("ConnectivitySample", "network"))
        assertTrue("ConnectivitySample.network $networks", networks.containsAll(ConnectivitySample.NETWORKS))
        assertEquals("Heartbeat.network", enumOf(property("Heartbeat", "network")), ConnectivitySample.NETWORKS)
        assertEquals("TapSource", enumOf(schemas.getValue("TapSource")), Tap.SOURCES)
        assertEquals("TapKind", enumOf(schemas.getValue("TapKind")), Tap.KINDS)
        assertEquals("Tap.local_result", enumOf(property("Tap", "local_result")), Tap.RESULTS)
        assertEquals("TapResult.server_result", enumOf(property("TapResult", "server_result")), Tap.RESULTS)
        assertEquals("TapResult.status", enumOf(property("TapResult", "status")), TapResult.STATUSES)
        assertEquals("ChildTripState", enumOf(schemas.getValue("ChildTripState")), Child.TRIP_STATES)
        assertEquals("ConsentStatus", enumOf(schemas.getValue("ConsentStatus")), Child.CONSENT_STATUSES)
        assertEquals("CardStatus", enumOf(schemas.getValue("CardStatus")), Child.CARD_STATUSES)
        assertEquals("TripEventRequest.kind", enumOf(property("TripEventRequest", "kind")), TripEventRequest.KINDS)
        assertEquals(
            "CardReadRequest.uid pattern",
            property("CardReadRequest", "uid")["pattern"],
            CardReadRequest.UID_PATTERN.pattern,
        )
    }

    @Test
    fun `limits match the contract`() {
        fun limit(schema: String, field: String, key: String) = (property(schema, field)[key] as Number).toInt()

        assertEquals(GpsTestRequest.MIN_SAMPLES, limit("GpsTestRequest", "samples", "minItems"))
        assertEquals(GpsTestRequest.MAX_SAMPLES, limit("GpsTestRequest", "samples", "maxItems"))
        assertEquals(GpsTestRequest.MAX_TEXT, limit("GpsTestRequest", "location_label", "maxLength"))
        assertEquals(GpsTestRequest.MAX_TEXT, limit("GpsTestRequest", "tester_name", "maxLength"))
        assertEquals(RouteRecordingRequest.MAX_POINTS, limit("RouteRecordingRequest", "points", "maxItems"))
        assertEquals(RouteRecordingRequest.MAX_STOPS, limit("RouteRecordingRequest", "stops", "maxItems"))
        assertEquals(RouteRecordingRequest.MAX_TEXT, limit("RouteRecordingRequest", "route_name", "maxLength"))
        assertEquals(RouteRecordingRequest.MAX_TEXT, limit("RouteRecordingStop", "name", "maxLength"))
        assertEquals(FieldLogRequest.MAX_ENTRIES, limit("FieldLogRequest", "nfc_reads", "maxItems"))
        assertEquals(FieldLogRequest.MAX_ENTRIES, limit("FieldLogRequest", "connectivity", "maxItems"))
        assertEquals(NfcRead.MAX_CARD_TYPE, limit("NfcRead", "card_type", "maxLength"))
        assertEquals(NfcRead.MAX_READ_MS, limit("NfcRead", "read_ms", "maximum"))
        assertEquals(TapBatch.MAX_TAPS, limit("TapBatch", "taps", "maxItems"))
        assertEquals(PingBatch.MAX_PINGS, limit("PingBatch", "pings", "maxItems"))
        assertEquals(TripEventRequest.MAX_NOTE, limit("TripEventRequest", "note", "maxLength"))
        assertEquals(OtpVerifyRequest.MAX_DEVICE_NAME, limit("OtpVerifyRequest", "device_name", "maxLength"))
    }

    /**
     * Compares one @Serializable class with its schema, then follows each nested class
     * into the property's own schema (named or inline). Requests: every field must be in
     * the schema; required fields must be neither nullable nor missing (nulls are left
     * out of the JSON). Responses: every field the app needs (no default) must be
     * required, so decoding cannot fail.
     */
    private fun walk(descriptor: SerialDescriptor, rawSchema: Map<String, Any?>, label: String, request: Boolean, problems: MutableList<String>) {
        val schema = flatten(rawSchema)
        val props = propertiesOf(schema)
        val required = (schema["required"] as List<String>?).orEmpty().toSet()
        val fields = descriptor.elementNames.toList()

        (fields - props.keys).forEach { problems += "$label.$it: not in the contract" }
        if (request) {
            (required - fields.toSet()).forEach { problems += "$label.$it: required by the contract, not sent" }
            fields.forEachIndexed { i, field ->
                if (field in required && descriptor.getElementDescriptor(i).isNullable) {
                    problems += "$label.$field: required by the contract but nullable (would be left out)"
                }
            }
        } else {
            fields.forEachIndexed { i, field ->
                if (!descriptor.isElementOptional(i) && field !in required) {
                    problems += "$label.$field: the app needs it but the contract does not require it"
                }
            }
        }
        for (i in 0 until descriptor.elementsCount) {
            val field = descriptor.getElementName(i)
            val propSchema = props[field] ?: continue
            nested(descriptor.getElementDescriptor(i), propSchema)?.let { (child, childSchema) ->
                walk(child, childSchema, "$label.$field", request, problems)
            }
        }
    }

    /** A class inside a property (itself or a list's element) with the matching schema; null for primitives and maps. */
    private fun nested(descriptor: SerialDescriptor, schema: Map<String, Any?>): Pair<SerialDescriptor, Map<String, Any?>>? {
        val resolved = flatten(schema)
        return when (descriptor.kind) {
            StructureKind.CLASS -> descriptor to resolved
            StructureKind.LIST -> (resolved["items"] as Map<String, Any?>?)?.let { nested(descriptor.getElementDescriptor(0), it) }
            else -> null
        }
    }

    /**
     * Follows `$ref`, merges `allOf`, and picks the non-null branch of a nullable `oneOf`.
     * A `oneOf` of several objects (ChildLive) becomes one object with every branch's
     * properties, where only what all branches require is required.
     */
    private fun flatten(schema: Map<String, Any?>): Map<String, Any?> {
        (schema["\$ref"] as String?)?.let { return flatten(schemas.getValue(it.substringAfterLast('/'))) }
        (schema["oneOf"] as List<Map<String, Any?>>?)?.let { branches ->
            val real = branches.filter { it["type"] != "null" }
            if (real.size == 1) return flatten(real.single())
            val objects = real.map(::flatten)
            if (objects.all { propertiesOf(it).isNotEmpty() }) {
                return mapOf(
                    "type" to "object",
                    "properties" to objects.fold(emptyMap<String, Any?>()) { acc, o -> acc + propertiesOf(o) },
                    "required" to objects.map { (it["required"] as List<String>?).orEmpty().toSet() }.reduce { a, b -> a intersect b }.toList(),
                )
            }
        }
        (schema["allOf"] as List<Map<String, Any?>>?)?.let { parts ->
            // Own properties plus each part's (if/then parts add none).
            val merged = listOf(schema - "allOf") + parts.map(::flatten)
            return mapOf(
                "type" to "object",
                "properties" to merged.fold(emptyMap<String, Any?>()) { acc, p -> acc + propertiesOf(p) },
                "required" to merged.flatMap { (it["required"] as List<String>?).orEmpty() },
            )
        }
        return schema
    }

    private fun operation(path: String, verb: String): Map<String, Any?> =
        (spec["paths"] as Map<String, Map<String, Any?>>).getValue(path)[verb] as Map<String, Any?>

    private fun resolveParameter(param: Map<String, Any?>): Map<String, Any?> =
        (param["\$ref"] as String?)?.let { sharedParameters.getValue(it.substringAfterLast('/')) } ?: param

    private fun resolveResponse(response: Map<String, Any?>): Map<String, Any?> = (response["\$ref"] as String?)?.let {
        (components["responses"] as Map<String, Map<String, Any?>>).getValue(it.substringAfterLast('/'))
    } ?: response

    private val SerialDescriptor.className get() = serialName.removeSuffix("?").substringAfterLast('.')

    private fun propertiesOf(schema: Map<String, Any?>): Map<String, Map<String, Any?>> =
        (schema["properties"] as Map<String, Map<String, Any?>>?).orEmpty()

    private fun property(schema: String, field: String): Map<String, Any?> =
        flatten(propertiesOf(flatten(schemas.getValue(schema))).getValue(field))

    private fun enumOf(schema: Map<String, Any?>): Set<String> = (flatten(schema)["enum"] as List<Any?>).map { it.toString() }.toSet()

    /** content.application/json.schema of a request body or response; null when it has no body. */
    private fun jsonSchema(holder: Map<String, Any?>): Map<String, Any?>? {
        val content = holder["content"] as Map<String, Map<String, Any?>>? ?: return null
        return content["application/json"]?.get("schema") as Map<String, Any?>?
    }
}

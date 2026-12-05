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
import java.io.File
import java.security.MessageDigest
import retrofit2.http.POST

/**
 * Fails when the app's device API models drift from the pinned tototwende-web contract
 * (contracts/openapi/api-v1.yaml, pinned by contracts/contract.lock). Moving the pin is
 * its own PR: `./gradlew pinContract test`, then fix what this test reports.
 *
 * Checks: the pinned file is unedited; every endpoint the app calls exists, is
 * implemented and takes/returns the schema the app uses; every field the app sends or
 * reads exists in its schema, and required fields are always present; the app's enum
 * values and limits match the contract's.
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
    private val schemas = (spec["components"] as Map<String, Any?>)["schemas"] as Map<String, Map<String, Any?>>

    /** Every DeviceService call: contract path → request body, success status, response body. */
    private data class Endpoint(val path: String, val request: KSerializer<*>, val status: String, val response: KSerializer<*>?)

    private val endpoints = mapOf(
        "enrol" to Endpoint("/device/enrol", EnrolRequest.serializer(), "201", EnrolResponse.serializer()),
        "gpsTest" to Endpoint("/device/gps-tests", GpsTestRequest.serializer(), "201", null),
        "routeRecording" to Endpoint("/device/route-recordings", RouteRecordingRequest.serializer(), "201", null),
        "fieldLog" to Endpoint("/device/field-logs", FieldLogRequest.serializer(), "201", null),
    )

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
        val calls = DeviceService::class.java.declaredMethods.mapNotNull { m -> m.getAnnotation(POST::class.java)?.let { m to it.value } }
        assertTrue("DeviceService has no @POST calls", calls.isNotEmpty())

        for ((method, appPath) in calls) {
            val endpoint = endpoints[method.name]
                ?: fail("DeviceService.${method.name} is not listed in ContractDriftTest.endpoints") as Nothing
            assertEquals("${method.name}: path", "${serverPath.trim('/')}${endpoint.path}", appPath)

            val operation = paths[endpoint.path]?.get("post") as Map<String, Any?>?
                ?: fail("POST ${endpoint.path} is not in the contract") as Nothing
            assertEquals("POST ${endpoint.path}: x-status", "implemented", operation["x-status"])
            assertEquals(
                "POST ${endpoint.path}: request schema",
                endpoint.request.descriptor.schemaName,
                refName(operation, "requestBody"),
            )
            assertEquals(
                "${method.name}: Kotlin body type",
                endpoint.request.descriptor.schemaName,
                method.parameterTypes.first().simpleName,
            )
            val responses = operation["responses"] as Map<Any, Map<String, Any?>>
            val success = responses.entries.firstOrNull { it.key.toString() == endpoint.status }?.value
                ?: fail("POST ${endpoint.path}: no ${endpoint.status} response") as Nothing
            endpoint.response?.let {
                assertEquals("POST ${endpoint.path}: response schema", it.descriptor.schemaName, refName(success, null))
            }
        }
        assertEquals("endpoints listed but not called", endpoints.keys, calls.map { it.first.name }.toSet())
    }

    @Test
    fun `request fields exist in the contract and required ones are always sent`() {
        val problems = mutableListOf<String>()
        endpoints.values.forEach { walk(it.request.descriptor, request = true, problems, mutableSetOf()) }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    @Test
    fun `response fields the app reads exist and are required`() {
        val problems = mutableListOf<String>()
        endpoints.values.mapNotNull { it.response }.forEach { walk(it.descriptor, request = false, problems, mutableSetOf()) }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    @Test
    fun `error bodies the app reads match Error and ValidationErrorBody`() {
        val readable = properties("Error") + properties("ValidationErrorBody")
        val missing = ApiError.serializer().descriptor.elementNames.toSet() - readable
        assertTrue("ApiError reads fields no error schema has: $missing", missing.isEmpty())
        assertTrue(
            "ErrorCode has no ${UploadOutcome.DEVICE_REVOKED}",
            UploadOutcome.DEVICE_REVOKED in enumOf(schemas.getValue("ErrorCode")),
        )
    }

    @Test
    fun `enum values the app sends are in the contract`() {
        assertEquals("Direction", RouteRecordingRequest.DIRECTIONS, enumOf(schemas.getValue("Direction")))
        val kinds = enumOf(property("FieldLogRequest", "kind"))
        assertTrue("FieldLogRequest.kind $kinds", setOf(FieldLogRequest.KIND_NFC_READ, FieldLogRequest.KIND_CONNECTIVITY).all { it in kinds })
        val networks = enumOf(property("ConnectivitySample", "network"))
        assertTrue("ConnectivitySample.network $networks", networks.containsAll(ConnectivitySample.NETWORKS))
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
    }

    /**
     * Compares one @Serializable class with the schema of the same name, then its nested
     * classes. Requests: every field must be in the schema; required fields must be
     * neither nullable nor missing (nulls are left out of the JSON). Responses: every
     * field the app needs (no default) must be required, so decoding cannot fail.
     */
    private fun walk(descriptor: SerialDescriptor, request: Boolean, problems: MutableList<String>, seen: MutableSet<String>) {
        val name = descriptor.schemaName
        if (!seen.add(name)) return
        val schema = schemas[name] ?: return run { problems += "$name: no schema of that name in the contract" }
        val props = properties(name)
        val required = (schema["required"] as List<String>?).orEmpty().toSet()
        val fields = descriptor.elementNames.toList()

        (fields - props).forEach { problems += "$name.$it: not in the contract" }
        if (request) {
            (required - fields.toSet()).forEach { problems += "$name.$it: required by the contract, not sent" }
            fields.forEachIndexed { i, field ->
                if (field in required && descriptor.getElementDescriptor(i).isNullable) {
                    problems += "$name.$field: required by the contract but nullable (would be left out)"
                }
            }
        } else {
            fields.forEachIndexed { i, field ->
                if (!descriptor.isElementOptional(i) && field !in required) {
                    problems += "$name.$field: the app needs it but the contract does not require it"
                }
            }
        }
        for (i in 0 until descriptor.elementsCount) {
            classOf(descriptor.getElementDescriptor(i))?.let { walk(it, request, problems, seen) }
        }
    }

    /** The class inside a property: itself, or a list's element; null for primitives and maps. */
    private fun classOf(descriptor: SerialDescriptor): SerialDescriptor? = when (descriptor.kind) {
        StructureKind.CLASS -> descriptor
        StructureKind.LIST -> classOf(descriptor.getElementDescriptor(0))
        else -> null
    }

    private val SerialDescriptor.schemaName get() = serialName.removeSuffix("?").substringAfterLast('.')

    private fun properties(schema: String): Set<String> =
        (schemas.getValue(schema)["properties"] as Map<String, Any?>?).orEmpty().keys

    private fun property(schema: String, field: String): Map<String, Any?> {
        val raw = (schemas.getValue(schema)["properties"] as Map<String, Map<String, Any?>>).getValue(field)
        return (raw["\$ref"] as String?)?.let { schemas.getValue(it.substringAfterLast('/')) } ?: raw
    }

    private fun enumOf(schema: Map<String, Any?>): Set<String> = (schema["enum"] as List<Any?>).map { it.toString() }.toSet()

    /** The schema name behind content.application/json.schema.$ref, optionally under [key]. */
    private fun refName(node: Map<String, Any?>, key: String?): String? {
        val holder = if (key == null) node else node[key] as Map<String, Any?>
        val content = holder["content"] as Map<String, Map<String, Any?>>
        val schema = content.getValue("application/json")["schema"] as Map<String, Any?>
        return (schema["\$ref"] as String?)?.substringAfterLast('/')
    }
}

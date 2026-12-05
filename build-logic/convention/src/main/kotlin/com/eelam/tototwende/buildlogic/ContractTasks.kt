package com.eelam.tototwende.buildlogic

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.TaskAction
import org.gradle.process.ExecOperations
import org.gradle.work.DisableCachingByDefault
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject

/*
 * The app pins the device API contract that tototwende-web owns
 * (contracts/openapi/api-v1.yaml, notes 04 §1, handbook §1). The pinned copy lives in
 * contracts/ with contracts/contract.lock; core/network's ContractDriftTest fails the
 * build when the app's request/response models drift from it. Moving the pin is its
 * own PR: ./gradlew pinContract, then fix whatever the drift test reports.
 */

/** The lock file: which contract is pinned, from where, and its SHA-256. */
internal data class ContractLock(val file: String, val version: String, val sourceRef: String, val sha256: String) {
    fun write(target: File) = target.writeText(
        """
        |# Pinned tototwende-web API contract (contracts/openapi/api-v1.yaml).
        |# Change only with ./gradlew pinContract, in its own PR. ContractDriftTest checks
        |# the app's models against the pinned file and that the file matches sha256.
        |file=$file
        |version=$version
        |source_ref=$sourceRef
        |sha256=$sha256
        |
        """.trimMargin(),
    )

    companion object {
        fun read(lock: File): ContractLock {
            if (!lock.isFile) throw GradleException("No $lock: run ./gradlew pinContract first.")
            val values = lock.readLines()
                .filter { it.isNotBlank() && !it.startsWith("#") }
                .associate { it.substringBefore('=').trim() to it.substringAfter('=').trim() }
            fun value(key: String) = values[key] ?: throw GradleException("$lock has no '$key'")
            return ContractLock(value("file"), value("version"), value("source_ref"), value("sha256"))
        }
    }
}

internal fun sha256(file: File): String =
    MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }

/** info.version: the first indented `version:` line (openapi: is not indented). */
internal fun contractVersion(spec: File): String =
    spec.useLines { lines ->
        lines.firstNotNullOfOrNull { Regex("""^\s+version:\s*['"]?([^'"\s]+)""").find(it)?.groupValues?.get(1) }
    } ?: throw GradleException("$spec has no info.version")

internal const val DEFAULT_CONTRACT_SOURCE = "../web-engine/contracts/openapi/api-v1.yaml"

/**
 * Copies the contract from a tototwende-web checkout into contracts/ and rewrites the lock.
 * `-PcontractSource=<path to api-v1.yaml>` (default: the sibling web-engine checkout);
 * `-PcontractRef=contracts-v1.2.0` to record a release tag instead of the commit.
 */
@DisableCachingByDefault(because = "Copies from outside the build on request")
abstract class PinContractTask : DefaultTask() {
    @get:Internal
    abstract val contractsDir: DirectoryProperty

    @get:Input
    abstract val source: Property<String>

    @get:Input
    @get:Optional
    abstract val sourceRef: Property<String>

    @get:Inject
    abstract val exec: ExecOperations

    @TaskAction
    fun pin() {
        val sourceFile = File(source.get()).canonicalFile
        if (!sourceFile.isFile) throw GradleException("No contract at $sourceFile. Pass -PcontractSource=<path to api-v1.yaml>.")
        val dir = contractsDir.get().asFile
        val pinned = File(dir, "openapi/api-v1.yaml").apply { parentFile.mkdirs() }
        sourceFile.copyTo(pinned, overwrite = true)

        val ref = sourceRef.orNull ?: gitRef(sourceFile)
        val lock = ContractLock("openapi/api-v1.yaml", contractVersion(pinned), ref, sha256(pinned))
        lock.write(File(dir, "contract.lock"))
        logger.lifecycle("Pinned contract ${lock.version} ($ref). Run ./gradlew test to see any drift.")
    }

    /** Last commit that touched the file, with "-dirty" if it has uncommitted changes. */
    private fun gitRef(file: File): String {
        fun git(vararg args: String): String? {
            val out = ByteArrayOutputStream()
            val result = exec.exec {
                commandLine("git", "-C", file.parentFile.path, *args)
                standardOutput = out
                errorOutput = ByteArrayOutputStream()
                isIgnoreExitValue = true
            }
            return out.toString().trim().takeIf { result.exitValue == 0 }
        }
        val commit = git("log", "-1", "--format=%H", "--", file.name)?.takeIf { it.isNotEmpty() }
            ?: return "unknown (not a git checkout)"
        val dirty = !git("status", "--porcelain", "--", file.name).isNullOrEmpty()
        if (dirty) logger.warn("The contract has uncommitted changes in tototwende-web; pin a committed version before merging.")
        return "tototwende-web@$commit" + if (dirty) "-dirty" else ""
    }
}

/**
 * Tells whether tototwende-web's contract has moved past the pin. Informational by
 * default (a newer contract is not drift: the app moves its pin in its own PR);
 * `-PcontractStrict=true` makes a difference fail.
 */
@DisableCachingByDefault(because = "Reads a file outside the build")
abstract class CheckContractUpstreamTask : DefaultTask() {
    @get:Internal
    abstract val contractsDir: DirectoryProperty

    @get:Input
    abstract val source: Property<String>

    @get:Input
    abstract val strict: Property<Boolean>

    @TaskAction
    fun check() {
        val lock = ContractLock.read(File(contractsDir.get().asFile, "contract.lock"))
        val sourceFile = File(source.get()).canonicalFile
        if (!sourceFile.isFile) {
            logger.lifecycle("No tototwende-web checkout at $sourceFile; pinned contract ${lock.version} (${lock.sourceRef}).")
            return
        }
        if (sha256(sourceFile) == lock.sha256) {
            logger.lifecycle("Pinned contract ${lock.version} matches tototwende-web.")
            return
        }
        val message = "tototwende-web's contract (${contractVersion(sourceFile)}) differs from the pin " +
            "(${lock.version}, ${lock.sourceRef}). Move the pin in its own PR: ./gradlew pinContract test"
        if (strict.get()) throw GradleException(message) else logger.warn(message)
    }
}

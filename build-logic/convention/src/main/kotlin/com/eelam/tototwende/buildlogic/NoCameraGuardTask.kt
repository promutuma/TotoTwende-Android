package com.eelam.tototwende.buildlogic

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.result.ResolvedComponentResult
import org.gradle.api.artifacts.result.ResolvedDependencyResult
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

/**
 * Non-negotiable N1 / ADR-009: no photos of children, ever.
 * Fails the build if the merged manifest asks for the camera, or if any runtime
 * dependency is a camera, barcode/QR or image-recognition library.
 */
@CacheableTask
abstract class NoCameraGuardTask : DefaultTask() {

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val mergedManifest: RegularFileProperty

    @get:Input
    abstract val runtimeDependencies: ListProperty<String>

    @get:OutputFile
    abstract val report: RegularFileProperty

    @TaskAction
    fun verify() {
        val problems = mutableListOf<String>()

        val manifest = mergedManifest.get().asFile.readText()
        FORBIDDEN_MANIFEST_NAMES
            .filter { manifest.contains("\"$it\"") }
            .forEach { problems += "Merged manifest declares $it" }

        runtimeDependencies.get()
            .filter { coordinate -> FORBIDDEN_DEPENDENCIES.any { coordinate.startsWith(it) } }
            .forEach { problems += "Runtime dependency $it is a camera/image library" }

        if (problems.isNotEmpty()) {
            throw GradleException(
                buildString {
                    appendLine("No-camera guard failed (N1: no photos of children, ever):")
                    problems.forEach { appendLine("  - $it") }
                    append("Remove the permission or dependency. Do not suppress this check.")
                },
            )
        }
        report.get().asFile.writeText("OK: no camera permission or camera/image libraries\n")
    }

    companion object {
        val FORBIDDEN_MANIFEST_NAMES = listOf(
            "android.permission.CAMERA",
            "android.hardware.camera",
            "android.hardware.camera.any",
            "android.hardware.camera.autofocus",
        )

        val FORBIDDEN_DEPENDENCIES = listOf(
            "androidx.camera:",
            "com.google.mlkit:barcode-scanning",
            "com.google.mlkit:face-detection",
            "com.google.mlkit:text-recognition",
            "com.google.mlkit:object-detection",
            "com.google.android.gms:play-services-mlkit-barcode-scanning",
            "com.google.android.gms:play-services-mlkit-face-detection",
            "com.google.android.gms:play-services-mlkit-text-recognition",
            "com.google.android.gms:play-services-code-scanner",
            "com.google.android.gms:play-services-vision",
            "com.google.zxing:",
            "com.journeyapps:zxing-android-embedded",
        )

        /** Flattens a resolved dependency graph into "group:name:version" coordinates. */
        fun coordinates(root: ResolvedComponentResult): List<String> {
            val seen = mutableSetOf<ResolvedComponentResult>()
            val queue = ArrayDeque(listOf(root))
            val result = sortedSetOf<String>()
            while (queue.isNotEmpty()) {
                val component = queue.removeFirst()
                if (!seen.add(component)) continue
                val id = component.id
                if (id is ModuleComponentIdentifier) {
                    result += "${id.group}:${id.module}:${id.version}"
                }
                component.dependencies
                    .filterIsInstance<ResolvedDependencyResult>()
                    .forEach { queue += it.selected }
            }
            return result.toList()
        }
    }
}

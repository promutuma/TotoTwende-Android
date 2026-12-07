// Puts the third-party Gradle plugins on the build classpath; modules apply them
// through the convention plugins in build-logic/.
plugins {
    // Root only: the JDK toolchain the code style tools below run on.
    `java-base`
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    // pinContract, checkContractUpstream: the pinned tototwende-web API contract (contracts/).
    alias(libs.plugins.tototwende.contract)
}

/*
 * Code style (handbook §2), on every module's Kotlin and the build scripts:
 *   ./gradlew ktlintCheck detekt     (CI runs both)
 *   ./gradlew ktlintFormat           (fixes what ktlint can)
 * Rules: .editorconfig and config/detekt/detekt.yml. detekt findings that predate the
 * check are in config/detekt/baseline.xml; new code must be clean.
 * The command-line tools run on a JDK 21 toolchain: the Gradle plugins don't see AGP 9's
 * built-in Kotlin, and detekt 1.23 can't run on JDK 25 (Android Studio's).
 */
val ktlint: Configuration by configurations.creating
val detekt: Configuration by configurations.creating

dependencies {
    ktlint(libs.ktlint.cli) {
        attributes { attribute(Bundling.BUNDLING_ATTRIBUTE, objects.named(Bundling.EXTERNAL)) }
    }
    detekt(libs.detekt.cli)
}

val styleJava = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(21) }
val kotlinSources = listOf("**/src/**/*.kt", "**/*.kts", "!**/build/**", "!build-logic/**/build/**")

fun JavaExec.ktlintTask(vararg extra: String) {
    group = "verification"
    javaLauncher = styleJava
    classpath = ktlint
    mainClass = "com.pinterest.ktlint.Main"
    jvmArgs("--add-opens=java.base/java.lang=ALL-UNNAMED")
    workingDir = rootDir
    args(kotlinSources + "--relative" + extra)
}

tasks.register<JavaExec>("ktlintCheck") {
    description = "Checks Kotlin code style with ktlint."
    ktlintTask("--reporter=plain", "--reporter=checkstyle,output=build/reports/ktlint.xml")
}

tasks.register<JavaExec>("ktlintFormat") {
    description = "Fixes Kotlin code style with ktlint where it can."
    ktlintTask("-F")
}

// Every module's Kotlin source folders, worked out once while configuring.
val detektInputs = subprojects.flatMap { p ->
    listOf("main", "test", "debug", "androidTest").map { p.file("src/$it/kotlin") }.filter { it.isDirectory }
}.joinToString(",")
val detektBaselineFile: File = file("config/detekt/baseline.xml")

fun JavaExec.detektTask(vararg extra: String) {
    group = "verification"
    javaLauncher = styleJava
    classpath = detekt
    mainClass = "io.gitlab.arturbosch.detekt.cli.Main"
    workingDir = rootDir
    // Plain values only, so the configuration cache can store the task.
    val inputs = detektInputs
    val baseline = detektBaselineFile
    val extraArgs = extra.toList()
    argumentProviders += CommandLineArgumentProvider {
        val useBaseline = baseline.isFile || "--create-baseline" in extraArgs
        listOf(
            "--input", inputs,
            "--config", "config/detekt/detekt.yml",
            "--build-upon-default-config",
            "--jvm-target", "17",
        ) + extraArgs + (if (useBaseline) listOf("--baseline", baseline.path) else emptyList())
    }
}

tasks.register<JavaExec>("detekt") {
    description = "Finds code smells with detekt."
    detektTask("--report", "txt:build/reports/detekt.txt")
}

tasks.register<JavaExec>("detektBaseline") {
    description = "Rewrites the detekt baseline with today's findings. Only when adopting new rules."
    detektTask("--create-baseline")
    isIgnoreExitValue = true
}

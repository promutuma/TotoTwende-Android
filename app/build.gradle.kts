import com.eelam.tototwende.buildlogic.TotoTwendeApp
import java.util.Properties

/** The release address until the production host is chosen (hosting, decision 6). */
val placeholderApiUrl = "https://api.tototwende.example/"
val releaseApiUrl: String = providers.gradleProperty("apiBaseUrl").getOrElse(placeholderApiUrl)

plugins {
    alias(libs.plugins.tototwende.android.application)
    alias(libs.plugins.tototwende.android.compose)
    alias(libs.plugins.tototwende.hilt)
}

android {
    namespace = TotoTwendeApp.NAMESPACE

    defaultConfig {
        applicationId = TotoTwendeApp.APPLICATION_ID
        versionCode = 1
        versionName = "0.2.0"
        // Production host is not chosen yet (hosting, decision 6). Pass
        // -PapiBaseUrl=https://api.<domain>/ ; a signed release refuses the placeholder.
        buildConfigField("String", "API_BASE_URL", "\"$releaseApiUrl\"")
        // The chooser's "Field tests" link (no enrolment). Off in release builds, so a pilot
        // parent never sees it; a field-test release build passes -PfieldTools=true.
        buildConfigField("boolean", "FIELD_TOOLS_LINK", providers.gradleProperty("fieldTools").getOrElse("false"))
        // The chooser's "Try a demo" link (sample data inside the app). Off in release builds;
        // a build for showing schools and funders passes -Pdemo=true.
        buildConfigField("boolean", "DEMO_LINK", providers.gradleProperty("demo").getOrElse("false"))
    }

    buildTypes {
        getByName("debug") {
            // The Android emulator reaches the developer's machine at 10.0.2.2
            // (web-engine: `laravel dev` serves http://127.0.0.1:8000).
            buildConfigField("String", "API_BASE_URL", "\"${providers.gradleProperty("apiBaseUrl").getOrElse("http://10.0.2.2:8000/")}\"")
            buildConfigField("boolean", "FIELD_TOOLS_LINK", "true")
            buildConfigField("boolean", "DEMO_LINK", "true")
        }
    }

    buildFeatures {
        buildConfig = true
    }

    // Release signing from keystore.properties (git-ignored) or TOTOTWENDE_* environment
    // variables (CI secrets). Without either, the release build is left unsigned.
    val signingProps = Properties().apply {
        rootProject.file("keystore.properties").takeIf { it.isFile }?.inputStream()?.use { load(it) }
    }
    fun signingValue(key: String, env: String): String? =
        signingProps.getProperty(key) ?: providers.environmentVariable(env).orNull

    val storePath = signingValue("storeFile", "TOTOTWENDE_KEYSTORE")
    if (storePath != null) {
        signingConfigs {
            create("release") {
                storeFile = rootProject.file(storePath)
                storePassword = signingValue("storePassword", "TOTOTWENDE_KEYSTORE_PASSWORD")
                keyAlias = signingValue("keyAlias", "TOTOTWENDE_KEY_ALIAS")
                keyPassword = signingValue("keyPassword", "TOTOTWENDE_KEY_PASSWORD")
            }
        }
        buildTypes.getByName("release").signingConfig = signingConfigs.getByName("release")
    }
}

// A signed release goes onto real tablets and phones: it must not point at the placeholder
// address (every call would look "offline") or at plain http. Unsigned release builds (CI's
// compile check) and demo builds, which answer inside the app, are not checked.
val releaseSigned = rootProject.file("keystore.properties").isFile || providers.environmentVariable("TOTOTWENDE_KEYSTORE").isPresent
val demoBuild = providers.gradleProperty("demo").getOrElse("false").toBoolean()
val checkReleaseApiUrl = tasks.register("checkReleaseApiUrl") {
    group = "verification"
    description = "Fails a signed release build that still has the placeholder or a non-https API address."
    val url = releaseApiUrl
    val placeholder = placeholderApiUrl
    val enforce = releaseSigned && !demoBuild
    doLast {
        if (!enforce) return@doLast
        if (url == placeholder) {
            throw GradleException(
                "Signed release with the placeholder API address $placeholder. " +
                    "Pass -PapiBaseUrl=https://<production host>/ (or -Pdemo=true for a demo build).",
            )
        }
        if (!url.startsWith("https://")) {
            throw GradleException("Signed release with a non-https API address: $url")
        }
    }
}
tasks.matching { it.name == "preReleaseBuild" }.configureEach { dependsOn(checkReleaseApiUrl) }

dependencies {
    implementation(projects.core.model)
    implementation(projects.core.designsystem)
    implementation(projects.feature.onboarding)
    implementation(projects.feature.bus)
    implementation(projects.feature.parent)
    implementation(projects.core.mode)
    implementation(projects.core.network)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.work.runtime)
    implementation(libs.hilt.work)
    ksp(libs.androidx.hilt.compiler)

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}

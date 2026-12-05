import com.android.build.api.artifact.SingleArtifact
import com.android.build.api.dsl.ApplicationExtension
import com.android.build.api.variant.ApplicationAndroidComponentsExtension
import com.eelam.tototwende.buildlogic.NoCameraGuardTask
import com.eelam.tototwende.buildlogic.TotoTwendeSdk
import com.eelam.tototwende.buildlogic.configureKotlinJvmTarget
import org.gradle.api.JavaVersion
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.getByType
import org.gradle.kotlin.dsl.register

class AndroidApplicationConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply("com.android.application")

        extensions.configure<ApplicationExtension> {
            compileSdk = TotoTwendeSdk.COMPILE
            defaultConfig {
                minSdk = TotoTwendeSdk.MIN
                targetSdk = TotoTwendeSdk.TARGET
                testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
                vectorDrawables.useSupportLibrary = true
            }
            compileOptions {
                sourceCompatibility = JavaVersion.VERSION_17
                targetCompatibility = JavaVersion.VERSION_17
            }
            buildTypes {
                getByName("debug") {
                    applicationIdSuffix = ".debug"
                    versionNameSuffix = "-debug"
                }
                getByName("release") {
                    isMinifyEnabled = true
                    isShrinkResources = true
                    proguardFiles(
                        getDefaultProguardFile("proguard-android-optimize.txt"),
                        "proguard-rules.pro",
                    )
                }
            }
            lint {
                abortOnError = true
                checkDependencies = true
            }
            packaging {
                resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
            }
        }
        configureKotlinJvmTarget()
        registerNoCameraGuard()
    }

    private fun Project.registerNoCameraGuard() {
        val components = extensions.getByType<ApplicationAndroidComponentsExtension>()
        components.onVariants { variant ->
            val suffix = variant.name.replaceFirstChar { it.uppercase() }
            val guard = tasks.register<NoCameraGuardTask>("noCameraGuard$suffix") {
                group = "verification"
                description = "Fails if the $suffix APK could use the camera (N1)."
                mergedManifest.set(variant.artifacts.get(SingleArtifact.MERGED_MANIFEST))
                runtimeDependencies.set(
                    variant.runtimeConfiguration.incoming.resolutionResult.rootComponent
                        .map { NoCameraGuardTask.coordinates(it) },
                )
                report.set(layout.buildDirectory.file("reports/no-camera/${variant.name}.txt"))
            }
            val gated = setOf("assemble$suffix", "bundle$suffix", "install$suffix")
            tasks.matching { it.name in gated }.configureEach { dependsOn(guard) }
            tasks.matching { it.name == "check" }.configureEach { dependsOn(guard) }
        }
    }
}

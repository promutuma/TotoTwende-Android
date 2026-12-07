import com.android.build.api.dsl.LibraryExtension
import com.eelam.tototwende.buildlogic.TotoTwendeSdk
import com.eelam.tototwende.buildlogic.configureKotlinJvmTarget
import com.eelam.tototwende.buildlogic.lib
import com.eelam.tototwende.buildlogic.libs
import org.gradle.api.JavaVersion
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.gradle.api.tasks.testing.Test
import org.gradle.kotlin.dsl.dependencies
import org.gradle.kotlin.dsl.withType

class AndroidLibraryConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply("com.android.library")

        extensions.configure<LibraryExtension> {
            compileSdk = TotoTwendeSdk.COMPILE
            defaultConfig {
                // The one app's floor; bus mode enforces Android 10 at runtime.
                minSdk = TotoTwendeSdk.MIN
                testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
                consumerProguardFiles("consumer-rules.pro")
            }
            compileOptions {
                sourceCompatibility = JavaVersion.VERSION_17
                targetCompatibility = JavaVersion.VERSION_17
            }
            lint {
                abortOnError = true
            }
            // Robolectric tests read the module's resources (strings, drawables).
            testOptions.unitTests.isIncludeAndroidResources = true
        }
        configureKotlinJvmTarget()
        // Modules without tests yet still get Robolectric's generated test config, which
        // Gradle 9 counts as test sources: an empty test run is fine there.
        tasks.withType<Test>().configureEach { failOnNoDiscoveredTests.set(false) }

        dependencies {
            add("testImplementation", libs.lib("junit"))
            add("testImplementation", libs.lib("robolectric"))
            add("testImplementation", libs.lib("androidx-test-core"))
        }
    }
}

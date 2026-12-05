plugins {
    alias(libs.plugins.tototwende.android.library)
    alias(libs.plugins.kotlin.serialization)
}

val contractsDir = rootProject.layout.projectDirectory.dir("contracts")

android {
    namespace = "com.eelam.tototwende.core.network"
    testOptions {
        unitTests.all {
            // ContractDriftTest reads the pinned contract; rerun it when the pin moves.
            it.systemProperty("tototwende.contractsDir", contractsDir.asFile.absolutePath)
            it.inputs.dir(contractsDir).withPathSensitivity(PathSensitivity.RELATIVE)
        }
    }
}

dependencies {
    api(projects.core.model)
    api(libs.kotlinx.serialization.json)
    api(libs.okhttp)
    implementation(libs.retrofit)
    implementation(libs.retrofit.kotlinx.serialization)
    implementation(libs.kotlinx.coroutines.core)

    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.snakeyaml)
    testImplementation(libs.kotlinx.coroutines.test)
}

plugins {
    alias(libs.plugins.tototwende.android.library)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.eelam.tototwende.core.network"
}

dependencies {
    api(projects.core.model)
    api(libs.kotlinx.serialization.json)
    api(libs.okhttp)
    implementation(libs.retrofit)
    implementation(libs.retrofit.kotlinx.serialization)
    implementation(libs.kotlinx.coroutines.core)

    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.kotlinx.coroutines.test)
}

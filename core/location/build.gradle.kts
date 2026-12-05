plugins {
    alias(libs.plugins.tototwende.android.library)
    alias(libs.plugins.tototwende.hilt)
}

android {
    namespace = "com.eelam.tototwende.core.location"
}

dependencies {
    api(projects.core.model)
    api(libs.kotlinx.coroutines.core)
    implementation(libs.androidx.core.ktx)
    implementation(libs.play.services.location)
    implementation(libs.kotlinx.coroutines.play.services)
}

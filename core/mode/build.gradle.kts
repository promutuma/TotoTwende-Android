plugins {
    alias(libs.plugins.tototwende.android.library)
    alias(libs.plugins.tototwende.hilt)
}

android {
    namespace = "com.eelam.tototwende.core.mode"
}

dependencies {
    api(libs.kotlinx.coroutines.core)
    implementation(libs.androidx.datastore.preferences)
}

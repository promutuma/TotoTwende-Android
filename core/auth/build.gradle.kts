plugins {
    alias(libs.plugins.tototwende.android.library)
    alias(libs.plugins.tototwende.hilt)
}

android {
    namespace = "com.eelam.tototwende.core.auth"
}

dependencies {
    implementation(libs.androidx.core.ktx)
}

plugins {
    alias(libs.plugins.tototwende.android.library)
    alias(libs.plugins.tototwende.android.compose)
}

android {
    namespace = "com.eelam.tototwende.feature.onboarding"
}

dependencies {
    implementation(projects.core.designsystem)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.navigation.compose)
}

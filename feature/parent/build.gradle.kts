plugins {
    alias(libs.plugins.tototwende.android.library)
    alias(libs.plugins.tototwende.android.compose)
    alias(libs.plugins.tototwende.hilt)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.eelam.tototwende.feature.parent"
}

// Rule (notes 07 §1.1): feature:parent never depends on feature:bus; only on core modules.
dependencies {
    implementation(projects.core.model)
    implementation(projects.core.designsystem)
    implementation(projects.core.network)
    implementation(projects.core.auth)
    implementation(projects.core.mode)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.hilt.navigation.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.play.services.auth.api.phone)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}

plugins {
    alias(libs.plugins.tototwende.android.library)
    alias(libs.plugins.tototwende.android.compose)
    alias(libs.plugins.tototwende.hilt)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.eelam.tototwende.feature.bus"
}

dependencies {
    implementation(projects.core.model)
    implementation(projects.core.designsystem)
    implementation(projects.core.location)
    implementation(projects.core.database)
    implementation(projects.core.nfc)
    implementation(projects.core.network)
    implementation(projects.core.auth)
    implementation(projects.core.mode)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.hilt.navigation.compose)
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.work.runtime)
    implementation(libs.hilt.work)
    ksp(libs.androidx.hilt.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}

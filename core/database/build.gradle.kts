plugins {
    alias(libs.plugins.tototwende.android.library)
    alias(libs.plugins.tototwende.hilt)
}

android {
    namespace = "com.eelam.tototwende.core.database"
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
    arg("room.generateKotlin", "true")
}

dependencies {
    api(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    api(libs.kotlinx.coroutines.core)
}

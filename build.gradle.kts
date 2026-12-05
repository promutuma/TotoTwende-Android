// Puts the third-party Gradle plugins on the build classpath; modules apply them
// through the convention plugins in build-logic/.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    // pinContract, checkContractUpstream: the pinned tototwende-web API contract (contracts/).
    alias(libs.plugins.tototwende.contract)
}

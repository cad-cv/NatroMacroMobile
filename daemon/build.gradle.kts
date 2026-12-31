// The daemon is packaged as an APK only because app_process can load one; it is never installed.
plugins { id("com.android.application") }
android {
    namespace = "bss.daemon"
    compileSdk { version = release(37) }
    defaultConfig {
        applicationId = "bss.daemon"
        minSdk = 35 // addUniqueIdAssociationByPort needs Android 15
        targetSdk = 37
        versionCode = 1
        versionName = "0.1-phase0"
        ndk { abiFilters += "arm64-v8a" } // for LiteRT; only AI gather needs it
    }
    sourceSets["main"].resources.directories += rootProject.file("third_party").path // Natro's files, unmodified
    lint { disable += setOf("PrivateApi", "DiscouragedPrivateApi", "BlockedPrivateApi", "SoonBlockedPrivateApi", "MissingApplicationIcon") }
}
dependencies { implementation(project(":engine")); implementation("com.google.ai.edge.litert:litert:1.4.2"); testImplementation("junit:junit:4.13.2") }

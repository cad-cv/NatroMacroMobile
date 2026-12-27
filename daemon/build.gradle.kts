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
    }
    lint { disable += setOf("PrivateApi", "DiscouragedPrivateApi", "BlockedPrivateApi", "SoonBlockedPrivateApi", "MissingApplicationIcon") }
}
dependencies { testImplementation("junit:junit:4.13.2") }

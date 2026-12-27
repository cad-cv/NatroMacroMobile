// Stand-in for Roblox (PLAN.md section 8b), built under two package names like two clones.
plugins { id("com.android.application") }
android {
    namespace = "bss.testtarget"
    compileSdk { version = release(37) }
    defaultConfig { minSdk = 35; targetSdk = 37; versionCode = 1; versionName = "1" }
    buildFeatures { buildConfig = true }
    flavorDimensions += "copy"
    productFlavors {
        create("one") {
            dimension = "copy"; applicationId = "bss.testtarget.one"
            manifestPlaceholders["label"] = "TestTarget ONE"
            buildConfigField("int", "COLOR", "0xFF1040A0")
        }
        create("two") {
            dimension = "copy"; applicationId = "bss.testtarget.two"
            manifestPlaceholders["label"] = "TestTarget TWO"
            buildConfigField("int", "COLOR", "0xFFA04010")
        }
    }
    lint { disable += "MissingApplicationIcon" }
}

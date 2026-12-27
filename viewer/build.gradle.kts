// Dashboard app for the host device (not the F4): shows the daemon's web page full-screen.
plugins { id("com.android.application") }
android {
    namespace = "bss.viewer"
    compileSdk { version = release(37) }
    defaultConfig { applicationId = "bss.viewer"; minSdk = 26; targetSdk = 37; versionCode = 1; versionName = "0.1-phase0" }
}
dependencies { compileOnly("androidx.annotation:annotation:1.9.1"); testImplementation("junit:junit:4.13.2") }

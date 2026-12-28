// Dashboard app for the host device (not the F4): shows the daemon's web page full-screen.
plugins { id("com.android.application") }
android {
    namespace = "bss.viewer"
    compileSdk { version = release(37) }
    defaultConfig { applicationId = "bss.viewer"; minSdk = 26; targetSdk = 37; versionCode = 3; versionName = "0.3-keepalive" }
}
dependencies {
    compileOnly("androidx.annotation:annotation:1.9.1")
    implementation("com.github.MuntashirAkon:libadb-android:3.1.1") // adb from this phone to itself and to the other one
    implementation("org.conscrypt:conscrypt-android:2.5.3")
    implementation("org.bouncycastle:bcprov-jdk15to18:1.81")
    testImplementation("junit:junit:4.13.2")
}

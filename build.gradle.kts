// AGP 9 compiles Kotlin itself in Android modules. The pure JVM modules (:ahk, :engine) use the Kotlin plugin it ships with.
plugins {
    id("com.android.application") version "9.5.3" apply false
    id("org.jetbrains.kotlin.jvm") version "2.2.10" apply false
}

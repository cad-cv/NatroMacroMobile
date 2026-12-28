pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement {
    repositories {
        google(); mavenCentral()
        maven("https://jitpack.io") { content { includeGroupByRegex("com\\.github\\.MuntashirAkon.*") } } // adb client of the dashboard app
    }
}
rootProject.name = "bss-macro"
include(":ahk", ":engine", ":daemon", ":testtarget", ":viewer")

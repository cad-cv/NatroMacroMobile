pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement { repositories { google(); mavenCentral() } }
rootProject.name = "bss-macro"
include(":ahk", ":engine", ":daemon", ":testtarget", ":viewer")

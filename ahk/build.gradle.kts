// AHK v2 subset interpreter for Natro's patterns and paths. No Android APIs, so it is tested on the PC.
plugins { id("org.jetbrains.kotlin.jvm") }
kotlin { jvmToolchain(17) }
dependencies { testImplementation("junit:junit:4.13.2") }
tasks.test {
    val natro = rootProject.file("third_party/natro")
    inputs.dir(natro)
    systemProperty("natro", natro.path)
    systemProperty("svg", layout.buildDirectory.dir("svg").get().asFile.path)
}

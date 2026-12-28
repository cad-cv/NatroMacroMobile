// Walk engine, vision matching and the macro's state machine. No Android APIs, so it is tested on the PC.
plugins { id("org.jetbrains.kotlin.jvm") }
kotlin { jvmToolchain(17) }
dependencies { api(project(":ahk")); testImplementation("junit:junit:4.13.2") }
tasks.test { maxParallelForks = 6; inputs.dir(rootProject.file("third_party/natro")); systemProperty("natro", rootProject.file("third_party/natro").path) }

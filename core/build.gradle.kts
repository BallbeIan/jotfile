// Pure Kotlin, no Android dependencies: Markdown scanning, formatting, undo, (later) front matter, file names, conflicts.
plugins {
    id("org.jetbrains.kotlin.jvm")
}

kotlin { jvmToolchain(17) }

dependencies {
    testImplementation(kotlin("test"))
}

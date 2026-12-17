plugins {
    // Downloads the JDK that gradle/gradle-daemon-jvm.properties asks for when it isn't installed.
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "intellij-astro-preview"

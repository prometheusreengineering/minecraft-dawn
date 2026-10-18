import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    java
    kotlin("jvm") version "2.4.0"
    kotlin("plugin.serialization") version "2.4.0"
    id("net.fabricmc.fabric-loom") version "1.18-SNAPSHOT"
}

group = property("group") as String
version = property("version") as String
description = "The Prometheus' patch for Dawn Client"

repositories {
    val libs = file(property("libs") as String)
    if (libs.exists() && libs.isDirectory) maven(libs) { name = "local libs" }
    maven("https://cootshk.dev/maven") { name = "cootshk.dev" }
    mavenCentral()
    maven("https://maven.fabricmc.net/") { name = "FabricMC" }
}

dependencies {
    // needed because loom, don't use any net.minecraft classes.
    minecraft("com.mojang:minecraft:${property("minecraft_version")}")
    implementation("net.fabricmc:fabric-loader:${property("loader_version")}")
    implementation("net.fabricmc:fabric-language-kotlin:${project.property("kotlin_loader_version")}")
    // not used, but needed for runClient
    implementation("net.fabricmc.fabric-api:fabric-api:${property("fabric_version")}")

    include(implementation("dev.cootshk:jsonproxy:${property("jsonproxy_version")}")!!)

}

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(25))
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
        freeCompilerArgs.add("-Xjdk-release=17")
    }
}

val includedLibs: Configuration by configurations.creating {
    isCanBeResolved = true
    isCanBeConsumed = false
    isTransitive = false
    extendsFrom(configurations["include"])
}
loom {
    mods {
        // langauge adapter + runClient = jank
        create("prometheus_dawn") {
            sourceSet(sourceSets.main.get())
            configuration(includedLibs)
        }
    }
}

// fabric.mod.json ships "${version}"/"${description}" placeholders; without this
// they reach the loader verbatim and it warns that the version isn't semver.
tasks.processResources {
    val props = mapOf(
        "version" to project.version.toString(),
        "description" to project.description.toString(),
    )
    inputs.properties(props)
    filesMatching("fabric.mod.json") { expand(props) }
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(17)
    options.encoding = "UTF-8"
}

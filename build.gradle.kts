import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    java
    kotlin("jvm") version "2.4.0"
    kotlin("plugin.serialization") version "2.4.0"
    id("com.gradleup.shadow") version "9.6.1"
}

group = property("group") as String
version = property("version") as String
description = "The Prometheus' patch for Dawn Client"

repositories {
    mavenCentral()
    maven("https://maven.prometheusreengineer.ing/") { name = "Prometheus" }
    maven("https://maven.fabricmc.net/") { name = "FabricMC" }
}

// Bundled into the jar and renamed under ing.prometheusreengineer.minecraft.dawn.shadow: the Prometheus loader adds the jar to the
// class path as it is (nested jars aren't loaded), and Feather doesn't bring Kotlin.
val shade: Configuration by configurations.creating
configurations.implementation { extendsFrom(shade) }

dependencies {
    shade("ing.prometheusreengineer:jsonproxy:${property("jsonproxy_version")}")
    shade("org.jetbrains.kotlinx:kotlinx-serialization-json:${property("serialization_version")}")
    shade(kotlin("stdlib"))
    // the in-game checks (verity/VerityChecks), a no-op outside Verity
    shade("ing.prometheusreengineer.verity:verity-api:${property("verity_api_version")}")

    // the game's, or the loader core's
    compileOnly("ing.prometheusreengineer.minecraft:minecraft-lib:${property("minecraft_lib_version")}")
    compileOnly("net.fabricmc:fabric-loader:${property("loader_version")}")
    compileOnly("org.jetbrains:annotations:26.0.2")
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

tasks.withType<JavaCompile>().configureEach {
    options.release.set(17)
    options.encoding = "UTF-8"
}

// the release asset: the loader takes the first .jar of the latest release
tasks.shadowJar {
    archiveClassifier.set("")
    configurations = listOf(shade)
    val shadow = "ing.prometheusreengineer.minecraft.dawn.shadow"
    relocate("kotlin", "$shadow.kotlin")
    relocate("kotlinx", "$shadow.kotlinx")
    relocate("ing.prometheusreengineer.jsonproxy", "$shadow.jsonproxy")
    relocate("ing.prometheusreengineer.verity.api", "$shadow.verity")
    exclude("org/jetbrains/annotations/**", "org/intellij/**", "META-INF/maven/**", "**/module-info.class")
}

tasks.jar {
    archiveClassifier.set("plain")
}

tasks.assemble {
    dependsOn(tasks.shadowJar)
}

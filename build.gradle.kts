plugins {
    java
    id("com.gradleup.shadow") version "9.6.1"
}

group = property("group") as String
version = property("version") as String
description = "The Prometheus' patch for Dawn Client"

repositories {
    mavenCentral()
    // our artifacts come only from our repository: Maven Central is never asked for them (it answers 429 under load)
    exclusiveContent {
        forRepository { maven("https://maven.prometheusreengineer.ing/") { name = "Prometheus" } }
        filter { includeGroupAndSubgroups("ing.prometheusreengineer") }
    }
}

// Bundled into the jar and renamed under ing.prometheusreengineer.minecraft.dawn.shadow: the Prometheus loader adds the jar to the
// class path as it is (nested jars aren't loaded).
val shade: Configuration by configurations.creating
configurations.implementation { extendsFrom(shade) }

dependencies {
    shade("ing.prometheusreengineer:jsonproxy:${property("jsonproxy_version")}")
    // the in-game checks (verity/VerityChecks), a no-op outside Verity
    shade("ing.prometheusreengineer.verity:verity-api:${property("verity_api_version")}")

    // the game's, or the loader core's
    compileOnly("ing.prometheusreengineer.minecraft:minecraft-lib:${property("minecraft_lib_version")}")
    compileOnly("org.jetbrains:annotations:26.0.2")
}

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(25))
}

// Java 8: Dawn's Forge 1.8.9 and 1.12.2 builds run it, and every newer Java runs Java 8 classes
tasks.withType<JavaCompile>().configureEach {
    options.release.set(8)
    options.encoding = "UTF-8"
    options.compilerArgs.add("-Xlint:-options") // --release 8 is deprecated on new JDKs, not removed
}

// the release asset: the loader takes the first .jar of the latest release
tasks.shadowJar {
    archiveClassifier.set("")
    configurations = listOf(shade)
    val shadow = "ing.prometheusreengineer.minecraft.dawn.shadow"
    relocate("ing.prometheusreengineer.jsonproxy", "$shadow.jsonproxy")
    relocate("ing.prometheusreengineer.verity.api", "$shadow.verity")
    exclude("org/jetbrains/annotations/**", "org/intellij/**", "META-INF/maven/**", "META-INF/*.kotlin_module", "**/module-info.class")
    manifest {
        // On NeoForge the loader adds the patch as a mod file: without a mod type, FML 11+ refuses it, and ModLauncher
        // 9+'s GAME layer needs a module name.
        attributes("FMLModType" to "GAMELIBRARY", "Automatic-Module-Name" to "prometheus.dawn")
    }
}

tasks.jar {
    archiveClassifier.set("plain")
}

tasks.assemble {
    dependsOn(tasks.shadowJar)
}

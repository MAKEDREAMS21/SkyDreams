import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("net.fabricmc.fabric-loom")
    kotlin("jvm")
    kotlin("plugin.serialization")
}

version = property("mod_version") as String
group = property("maven_group") as String

base {
    archivesName.set(property("archives_base_name") as String)
}

repositories {
    mavenCentral()
    maven {
        name = "Hypixel"
        url = uri("https://repo.hypixel.net/repository/Hypixel/")
    }
    exclusiveContent {
        forRepository {
            maven {
                name = "Modrinth"
                url = uri("https://api.modrinth.com/maven")
            }
        }
        filter {
            includeGroup("maven.modrinth")
        }
    }
}

dependencies {
    minecraft("com.mojang:minecraft:${property("minecraft_version")}")
    implementation("net.fabricmc:fabric-loader:${property("loader_version")}")
    implementation("net.fabricmc.fabric-api:fabric-api:${property("fabric_api_version")}")
    implementation("net.fabricmc:fabric-language-kotlin:${property("fabric_kotlin_version")}")

    // Official Hypixel Mod API (compile against API, run Fabric mod implementation in dev client)
    implementation("net.hypixel:mod-api:${property("hypixel_mod_api_version")}")
    runtimeOnly("maven.modrinth:hypixel-mod-api:${property("hypixel_mod_api_fabric_version")}")
}

tasks.processResources {
    val props = mapOf(
        "version" to project.version.toString(),
        "minecraft_version" to project.property("minecraft_version").toString(),
        "loader_version" to project.property("loader_version").toString(),
        "fabric_kotlin_version" to project.property("fabric_kotlin_version").toString(),
    )
    inputs.properties(props)

    filesMatching("fabric.mod.json") {
        expand(props)
    }

    from("data/magic_find.json") {
        into("assets/skydreams/data")
    }
    from("data/tracking.json") {
        into("assets/skydreams/data")
    }
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(25))
    }
    withSourcesJar()
    sourceCompatibility = JavaVersion.VERSION_25
    targetCompatibility = JavaVersion.VERSION_25
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(25)
    options.encoding = "UTF-8"
}

kotlin {
    jvmToolchain(25)
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_25)
    }
}

tasks.jar {
    val projectName = project.name
    inputs.property("projectName", projectName)
    if (file("LICENSE").exists()) {
        from("LICENSE") {
            rename { "${it}_$projectName" }
        }
    }
}

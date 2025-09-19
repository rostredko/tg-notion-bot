plugins {
    kotlin("jvm") version "2.1.20"
    kotlin("plugin.serialization") version "2.1.20"
    application
}

group = "tech.evenmore"
version = "0.0.1"

repositories {
    mavenCentral()
}

kotlin {
    jvmToolchain(18)
}

val ktorVersion = "3.2.3"

dependencies {
    implementation(platform("io.ktor:ktor-bom:$ktorVersion"))

    // --- Server ---
    implementation("io.ktor:ktor-server-core-jvm")
    implementation("io.ktor:ktor-server-netty-jvm")
    implementation("io.ktor:ktor-server-content-negotiation-jvm")
    implementation("io.ktor:ktor-serialization-jackson-jvm")
    implementation("io.ktor:ktor-server-config-yaml-jvm")
    implementation("io.ktor:ktor-server-request-validation-jvm")

    // --- Client ---
    implementation("io.ktor:ktor-client-core-jvm")
    implementation("io.ktor:ktor-client-cio-jvm")
    implementation("io.ktor:ktor-client-java:3.0.1")
    implementation("io.ktor:ktor-client-content-negotiation-jvm")
    implementation("io.ktor:ktor-serialization-jackson-jvm")
    implementation("com.fasterxml.jackson.module:jackson-module-kotlin:2.17.2")
    implementation("com.fasterxml.jackson.datatype:jackson-datatype-jsr310:2.17.2")

    // --- kotlinx ---
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("io.ktor:ktor-serialization-kotlinx-json:3.0.1")

    // --- Telegram API ---
    implementation("dev.inmo:tgbotapi:28.0.0")

    // --- Logs ---
    implementation("ch.qos.logback:logback-classic:1.5.6")

    // --- Firestore ---
    implementation("com.google.cloud:google-cloud-firestore:3.18.0")

    testImplementation(kotlin("test"))
}

application {
    mainClass.set("tech.evenmore.ApplicationKt")
}
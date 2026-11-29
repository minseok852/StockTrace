plugins {
    kotlin("jvm") version "2.2.10"
    application
}

repositories { mavenCentral() }

dependencies {
    implementation("com.google.code.gson:gson:2.11.0")
    implementation("com.google.api.grpc:grpc-google-cloud-firestore-v1:3.53.0")
    runtimeOnly("io.grpc:grpc-netty-shaded:1.85.1")
    testImplementation("junit:junit:4.13.2")
}

kotlin { jvmToolchain(21) }

application {
    mainClass.set("com.example.stocktrace.backend.ServerKt")
}

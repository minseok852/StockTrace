plugins {
    kotlin("jvm") version "2.2.10"
    application
}

repositories { mavenCentral() }

dependencies {
    implementation("com.google.firebase:firebase-admin:9.4.3")
    implementation("org.xerial:sqlite-jdbc:3.47.2.0")
    implementation("com.google.guava:guava:33.7.2-jre")
    implementation("com.google.code.gson:gson:2.11.0")
    implementation("com.google.api.grpc:grpc-google-cloud-firestore-v1:3.53.0")
    runtimeOnly("io.grpc:grpc-netty-shaded:1.85.1")
    testImplementation("junit:junit:4.13.2")
}

kotlin { jvmToolchain(21) }

application {
    mainClass.set("com.example.stocktrace.backend.ServerKt")
}

// Use the installed lib directory directly to stay within cmd.exe's expanded command limit.
tasks.startScripts {
    doLast {
        windowsScript.writeText(windowsScript.readText().replace(
            Regex("(?im)^set CLASSPATH=[^\\r\\n]*"), "set CLASSPATH=%APP_HOME%\\\\lib\\\\*"
        ))
    }
}

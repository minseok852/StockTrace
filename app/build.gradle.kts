import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.result.ResolvedDependencyResult
import org.gradle.api.attributes.Category
import java.util.Properties

plugins {
    id("com.google.gms.google-services") version "4.6.0" apply false
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

abstract class ReleaseLicenseTestArgs : CommandLineArgumentProvider {
    @get:Input abstract val coordinates: ListProperty<String>
    override fun asArguments() = listOf("-Dstocktrace.releaseLibraries=" + coordinates.get().joinToString(","))
}

// Compare the notice table with shipped direct modules, including the Kotlin runtime added by AGP.
tasks.withType<Test>().configureEach {
    val releaseLibraries = configurations.named("releaseRuntimeClasspath").flatMap { it.incoming.resolutionResult.rootComponent }.map { root ->
        root.dependencies.filterIsInstance<ResolvedDependencyResult>().filter { dependency ->
            !dependency.isConstraint && dependency.resolvedVariant.attributes.getAttribute(Category.CATEGORY_ATTRIBUTE)?.name == Category.LIBRARY
        }.map { (it.selected.id as ModuleComponentIdentifier).displayName }.sorted()
    }
    jvmArgumentProviders.add(objects.newInstance<ReleaseLicenseTestArgs>().apply { coordinates.set(releaseLibraries) })
}

if (file("google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
}

val localSettings = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.isFile) file.inputStream().use { load(it) }
}

android {
    namespace = "com.example.stocktrace"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.example.stocktrace"
        minSdk = 24
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"
        resValue("string", "account_stock_api", providers.gradleProperty("stocktraceApiUrl")
            .orElse(localSettings.getProperty("stocktraceApiUrl", "http://10.0.2.2:8080/api/v1")).get())

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildFeatures {
        resValues = true
        compose = true
    }

    buildTypes {
        release {
            optimization {
                enable = false
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("com.google.code.gson:gson:2.11.0")
    implementation(platform("com.google.firebase:firebase-bom:34.3.0"))
    implementation("com.google.firebase:firebase-auth")
    implementation("com.google.firebase:firebase-firestore")
    implementation("androidx.credentials:credentials:1.6.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.6.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
}

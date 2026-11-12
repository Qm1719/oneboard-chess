import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.kotlin.serialization)
}

val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) {
        file.inputStream().use { load(it) }
    }
}

/** Java string literal for a BuildConfig field. The value is never logged. */
fun buildConfigString(propertyName: String): String {
    val escaped = localProperties.getProperty(propertyName).orEmpty()
        .replace("\\", "\\\\")
        .replace("\"", "\\\"")
        .replace("\r", "")
        .replace("\n", "")
    return "\"$escaped\""
}

android {
    namespace = "com.phubv.oneboard"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.phubv.oneboard"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"

        // AC-30: the Jamendo client_id comes from gitignored local.properties, empty until set.
        buildConfigField("String", "JAMENDO_CLIENT_ID", buildConfigString("JAMENDO_CLIENT_ID"))
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

// The engine .so files in src/main/jniLibs are committed; Gradle does not run Cargo (AC-35).
// Developers with Rust, the NDK and cargo-ndk can opt in: ./gradlew assembleDebug -PbuildEngine=true
if (providers.gradleProperty("buildEngine").orNull == "true") {
    val buildEngine = tasks.register<Exec>("buildEngine") {
        group = "build"
        description = "Rebuilds liboneboard_engine.so with scripts/build-engine.sh"
        workingDir = rootDir
        commandLine("bash", "scripts/build-engine.sh")
    }
    tasks.named("preBuild") { dependsOn(buildEngine) }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.hilt.android)
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.session)
    implementation(libs.retrofit)
    implementation(libs.retrofit.converter.kotlinx.serialization)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    ksp(libs.hilt.compiler)
    ksp(libs.androidx.room.compiler)

    debugImplementation(libs.androidx.compose.ui.tooling)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}

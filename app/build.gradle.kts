plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// The Google Services plugin needs app/google-services.json (downloaded from the
// Firebase console). It is applied only when that file exists so the project still
// builds before Firebase is set up; the app then shows a setup screen instead.
if (file("google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
}

android {
    namespace = "com.example.expensecalculator"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.example.expensecalculator"
        minSdk = 26
        targetSdk = 37
        // CI passes -PversionCode=<run number> so every build it ships is newer than the last.
        versionCode = (findProperty("versionCode") as String?)?.toIntOrNull() ?: 1
        versionName = (findProperty("versionName") as String?) ?: "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // Release signing comes from environment variables (GitHub secrets in CI). Without them a
    // release build is left unsigned, so nothing secret ever has to live in the repository.
    val keystorePath: String? = System.getenv("ANDROID_KEYSTORE_PATH")
    signingConfigs {
        if (keystorePath != null && file(keystorePath).exists()) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("ANDROID_KEY_ALIAS")
                keyPassword = System.getenv("ANDROID_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            signingConfigs.findByName("release")?.let { signingConfig = it }
            // Phones are ARM; leaving out the emulator (x86) libraries keeps the AI runtime's ~24 MB for them out of the APK.
            ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
            optimization {
                enable = false
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
    // The translations are shared with the web app. As Java resources they work in unit tests too.
    sourceSets["main"].resources.srcDir("../i18n")
    packaging { resources.excludes += "/README.md" }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.navigation.compose)

    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.firebase.firestore)
    implementation(libs.firebase.messaging)
    implementation(libs.kotlinx.coroutines.play.services)

    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services)
    implementation(libs.googleid)

    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.biometric)
    // On-device AI assistant (Gemma 4 E2B through Google's LiteRT-LM runtime).
    implementation(libs.litertlm.android)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.fragment.ktx)

    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}

// Scores a real on-device model against the assistant's test set, on this computer (opt-in, never in CI):
// ./gradlew :app:testDebugUnitTest --tests '*ModelEval*' -PassistantModel=/path/to/model.litertlm
providers.gradleProperty("assistantModel").orNull?.let { model ->
    dependencies { testImplementation(libs.litertlm.jvm) }
    configurations.matching { it.name.endsWith("UnitTestRuntimeClasspath") }.configureEach {
        exclude(group = "com.google.ai.edge.litertlm", module = "litertlm-android")
    }
    tasks.withType<Test>().configureEach {
        systemProperty("assistant.model", model)
        systemProperty("assistant.cases", providers.gradleProperty("assistantCases").orNull ?: "")
        systemProperty("assistant.mode", providers.gradleProperty("assistantMode").orNull ?: "")
        systemProperty("assistant.gpu", providers.gradleProperty("assistantGpu").orNull ?: "false")
        maxHeapSize = "2g"
        outputs.upToDateWhen { false }
    }
}

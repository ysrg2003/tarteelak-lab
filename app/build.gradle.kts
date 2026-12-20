import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val localProps = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}
val quranLabKey: String = providers.environmentVariable("QURANLAB_KEY").orNull
    ?.takeIf { it.isNotBlank() }
    ?: localProps.getProperty("QURANLAB_KEY", "")

android {
    namespace = "com.example.quranoffline"
    compileSdk = 35

    defaultConfig {
        applicationId = System.getenv("RECLONE_APP_ID") ?: "com.example.quranoffline"
        minSdk = 26
        targetSdk = 35
        versionCode = 39
        manifestPlaceholders["appLabel"] = System.getenv("RECLONE_APP_LABEL_HEX")?.let { h -> String(h.chunked(2).map { it.toInt(16).toByte() }.toByteArray(), Charsets.UTF_8) } ?: System.getenv("RECLONE_APP_LABEL") ?: "Quran Memorization Online"
        versionName = "1.0.12"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        // Private release key lives outside the repo; path and password come from the build environment only.
        System.getenv("RECLONE_KS")?.let { ks ->
            create("reclone") {
                storeFile = file(ks)
                storePassword = System.getenv("RECLONE_KS_PASS")
                keyAlias = "reclone"
                keyPassword = System.getenv("RECLONE_KS_PASS")
            }
        }
    }

    buildTypes {
        release {
            // 1.0.10: 1.0.9 plus R8 shrinking and unused-resource removal (approved by the owner on the 1.0.9-r8test build).
            signingConfig = if (System.getenv("RECLONE_KS") != null) signingConfigs.getByName("reclone") else signingConfigs.getByName("debug")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // TajweedFormer's x86_64 library is for emulators with a development key only; ship phone ABIs in release.
            ndk {
                abiFilters += listOf("arm64-v8a", "armeabi-v7a")
            }
        }
    }

    flavorDimensions += "distribution"
    productFlavors {
        create("online") {
            dimension = "distribution"
            applicationIdSuffix = System.getenv("RECLONE_ID_SUFFIX") ?: ".apiaudioreclone"
            buildConfigField("boolean", "OFFLINE_DISTRIBUTION", "false")
            // Owner's own content host (Quran Foundation Content Sync output). Empty = not configured.
            buildConfigField("String", "CONTENT_BASE_URL", "\"" + (System.getenv("RECLONE_CONTENT_URL") ?: "") + "\"")
            // Access key the host checks once enforcement is on. Supplied at build time; never in the repository.
            buildConfigField("String", "CONTENT_KEY", "\"" + (System.getenv("RECLONE_CONTENT_KEY") ?: "") + "\"")
            // Speech-comparison forms only. The online build uses the same host as everything else.
            buildConfigField("String", "FORMS_BASE_URL", "\"" + (System.getenv("RECLONE_CONTENT_URL") ?: "") + "\"")
            buildConfigField("String", "FORMS_KEY", "\"" + (System.getenv("RECLONE_CONTENT_KEY") ?: "") + "\"")
            // Quran Lab TajweedFormer V4 SDK key (from sdk.quranlab.ai). Read from QURANLAB_KEY env or git-ignored local.properties.
            buildConfigField("String", "QURANLAB_KEY", "\"$quranLabKey\"")
        }
        create("offline") {
            dimension = "distribution"
            applicationIdSuffix = ".offline"
            versionNameSuffix = "-offline"
            buildConfigField("boolean", "OFFLINE_DISTRIBUTION", "true")
            buildConfigField("String", "CONTENT_BASE_URL", "\"\"")
            buildConfigField("String", "CONTENT_KEY", "\"\"")
            // The offline build keeps its text and audio bundled and needs no connection to work. It may still fetch the
            // speech-comparison forms when a connection happens to be there; with no connection it uses what it has.
            buildConfigField("String", "FORMS_BASE_URL", "\"" + (System.getenv("RECLONE_CONTENT_URL") ?: "https://quran-content.pages.dev") + "\"")
            buildConfigField("String", "FORMS_KEY", "\"" + (System.getenv("RECLONE_CONTENT_KEY") ?: "") + "\"")
            buildConfigField("String", "QURANLAB_KEY", "\"$quranLabKey\"")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    androidResources {
        noCompress += listOf("mp3", "m4a")
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:core:1.6.1")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    debugImplementation("androidx.compose.ui:ui-tooling")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    // Quran Lab TajweedFormer V4 offline on-device recitation engine (NPL-1.3).
    // Model weights (~55.5 MB encrypted) are downloaded on first use by the SDK and verified by Quran Lab Core.
    implementation("ai.quranlab:tajweedformer:4.1.2")
    implementation("ai.quranlab:tajweedformer-compose:4.1.2")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20231013")
}

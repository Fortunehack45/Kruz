import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.kruz.app"
    compileSdk = 36

    val ciRunNumber = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1

    defaultConfig {
        applicationId = "xyz.kruzsocial.app"
        minSdk = 24
        targetSdk = 35
        versionCode = 100 + ciRunNumber
        versionName = "1.0.$ciRunNumber"
    }

    flavorDimensions += "distribution"
    productFlavors {
        create("direct") {
            dimension = "distribution"
            buildConfigField("Boolean", "ENABLE_SELF_UPDATE", "true")
            buildConfigField("String", "DISTRIBUTION_CHANNEL", "\"direct\"")
        }
        create("play") {
            dimension = "distribution"
            buildConfigField("Boolean", "ENABLE_SELF_UPDATE", "false")
            buildConfigField("String", "DISTRIBUTION_CHANNEL", "\"play\"")
        }
    }

    val keystorePropsFile = rootProject.file("keystore.properties")
    val keystoreProps = Properties().apply {
        if (keystorePropsFile.exists()) {
            keystorePropsFile.inputStream().use { load(it) }
        }
    }
    val uploadStorePath = (System.getenv("KRUZ_UPLOAD_STORE_FILE") ?: keystoreProps.getProperty("storeFile")).orEmpty().trim()
    val uploadStorePass = (System.getenv("KRUZ_UPLOAD_STORE_PASSWORD") ?: keystoreProps.getProperty("storePassword")).orEmpty().trim()
    val uploadKeyAlias = (System.getenv("KRUZ_UPLOAD_KEY_ALIAS") ?: keystoreProps.getProperty("keyAlias")).orEmpty().trim()
    val uploadKeyPass = (System.getenv("KRUZ_UPLOAD_KEY_PASSWORD") ?: keystoreProps.getProperty("keyPassword")).orEmpty().trim()
    val uploadStoreFile = if (uploadStorePath.isNotEmpty()) {
        val fProject = file(uploadStorePath)
        val fRoot = rootProject.file(uploadStorePath)
        when {
            fProject.exists() -> fProject
            fRoot.exists() -> fRoot
            else -> null
        }
    } else null
    val hasReleaseSigning = uploadStoreFile != null &&
        uploadStorePass.isNotEmpty() &&
        uploadKeyAlias.isNotEmpty() &&
        uploadKeyPass.isNotEmpty()

    signingConfigs {
        getByName("debug") {
            val stableKs = file("kruz-debug.keystore")
            if (stableKs.exists()) {
                storeFile = stableKs
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
        if (hasReleaseSigning) {
            create("release") {
                storeFile = uploadStoreFile
                storePassword = uploadStorePass
                keyAlias = uploadKeyAlias
                keyPassword = uploadKeyPass
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            isReturnDefaultValues = true
            all {
                it.forkEvery = 16L
            }
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material3:material3-window-size-class")
    implementation("androidx.window:window:1.3.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("androidx.media3:media3-exoplayer:1.5.1")
    implementation("androidx.media3:media3-datasource-okhttp:1.5.1")
    implementation("com.google.mlkit:face-detection:16.1.7")
    implementation("com.google.firebase:firebase-messaging:24.1.0")
    implementation("dev.chrisbanes.haze:haze:1.1.1")
    debugImplementation("androidx.compose.ui:ui-tooling")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation(composeBom)
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

if (file("google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
}

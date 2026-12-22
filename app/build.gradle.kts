import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

// Release signing is optional: without keystore.properties (see
// keystore.properties.example) the release APK is built unsigned.
// Neither that file nor the keystore may be committed; .gitignore covers both.
val keystoreFile: File = rootProject.file("keystore.properties")
val keystore: Map<String, String>? = if (keystoreFile.exists()) {
    val properties = Properties().apply { keystoreFile.reader().use(::load) }
    listOf("storeFile", "storePassword", "keyAlias", "keyPassword").associateWith { name ->
        properties.getProperty(name)?.trim()?.ifEmpty { null }
            ?: throw GradleException("keystore.properties: '$name' is missing.")
    }.also {
        // Better than an APK that silently stays unsigned.
        val store = rootProject.file(it.getValue("storeFile"))
        if (!store.isFile) throw GradleException("keystore.properties: no keystore at $store")
    }
} else {
    null
}

android {
    // The code keeps the package of the app's former name; only applicationId is the app's identity.
    namespace = "com.orderafk.sadetv"
    compileSdk = 35

    defaultConfig {
        applicationId = "app.etona"
        minSdk = 26
        targetSdk = 35
        versionCode = 4
        versionName = "1.2.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables.useSupportLibrary = false
    }

    androidResources {
        // Turkish-only UI: drop the unused translations bundled in libraries.
        localeFilters += listOf("tr")
    }

    signingConfigs {
        keystore?.let {
            create("release") {
                storeFile = rootProject.file(it.getValue("storeFile"))
                storePassword = it.getValue("storePassword")
                keyAlias = it.getValue("keyAlias")
                keyPassword = it.getValue("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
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

    packaging {
        resources {
            excludes += setOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "/META-INF/*.version",
                "/META-INF/*.kotlin_module",
                "DebugProbesKt.bin",
            )
        }
    }

    testOptions {
        // Lets Robolectric tests read the real merged assets and resources.
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.maxParallelForks = (Runtime.getRuntime().availableProcessors() / 2).coerceAtLeast(1)
        }
    }

    lint {
        // Single-locale (Turkish) app; library-provided English defaults are expected.
        // SDK 35 and the dependency versions are pinned on purpose by SPEC.md
        // (newer AndroidX releases require compileSdk 36+), so "newer version"
        // nags are noise here.
        disable += setOf(
            "MissingTranslation",
            "OldTargetApi",
            "GradleDependency",
            "AndroidGradlePluginVersion",
        )
        abortOnError = true
        checkReleaseBuilds = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
    arg("room.generateKotlin", "true")
}

dependencies {
    // AndroidX core + lifecycle
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    // Compose (Material 3 for touch, tv-material for TV)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.tv.material)
    debugImplementation(libs.androidx.compose.ui.tooling)

    // Player
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.exoplayer.hls)
    implementation(libs.androidx.media3.datasource.okhttp)
    implementation(libs.androidx.media3.ui)

    // Data
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)

    testImplementation(libs.junit)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.media3.test.utils.robolectric)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.okhttp.tls)
}

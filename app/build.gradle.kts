import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// Optional release signing: set these env vars (CI secrets) or the build falls back to the debug key,
// which still produces an installable APK for sideloading.
val ksPath: String? = System.getenv("NOVA_KEYSTORE_PATH")
val hasKeystore = !ksPath.isNullOrBlank() && file(ksPath).exists()

android {
    namespace = "com.songrichard.novastream"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.songrichard.novastream"
        minSdk = 24
        targetSdk = 35
        versionCode = (System.getenv("NOVA_VERSION_CODE") ?: "1").toInt()
        versionName = System.getenv("NOVA_VERSION_NAME") ?: "1.0.0"
    }

    // keep the APK light: only French + English strings from every dependency
    androidResources { localeFilters += listOf("en", "fr") }

    // One APK per CPU architecture: the Python + FFmpeg engine is the heavy part, so a phone only gets its own ABI.
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a")   // real phones only; x86 is emulator-only
            isUniversalApk = project.hasProperty("universalApk")
        }
    }

    signingConfigs {
        if (hasKeystore) {
            create("release") {
                storeFile = file(ksPath!!)
                storePassword = System.getenv("NOVA_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("NOVA_KEY_ALIAS")
                keyPassword = System.getenv("NOVA_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            // R8 + resource shrinking on (keep rules in proguard-rules.pro); build with -PnoMinify to turn it off
            isMinifyEnabled = !project.hasProperty("noMinify")
            isShrinkResources = !project.hasProperty("noMinify")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (hasKeystore) signingConfigs.getByName("release") else signingConfigs.getByName("debug")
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
        // REQUIRED by youtubedl-android: python/ffmpeg binaries are extracted from lib/ at install time
        jniLibs { useLegacyPackaging = true }
        resources {
            excludes += setOf(
                "/META-INF/{AL2.0,LGPL2.1}", "META-INF/DEPENDENCIES", "META-INF/LICENSE*", "META-INF/NOTICE*",
                "META-INF/*.kotlin_module", "DebugProbesKt.bin", "kotlin-tooling-metadata.json",
            )
        }
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

val ytdlVersion: String = (findProperty("ytdlVersion") as String?) ?: libs.versions.ytdl.get()

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.icons.extended)   // R8 strips every icon we do not use
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel)
    implementation(libs.androidx.splashscreen)
    implementation(libs.coil.compose)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.ui)
    implementation(libs.media3.session)           // background music: MediaSession + media notification
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.kotlinx.coroutines.android)

    // the download engine
    implementation("io.github.junkfood02.youtubedl-android:library:$ytdlVersion")
    implementation("io.github.junkfood02.youtubedl-android:ffmpeg:$ytdlVersion")

    testImplementation(libs.junit)
}

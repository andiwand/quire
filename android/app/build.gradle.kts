import java.net.URI
import java.security.MessageDigest

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.spotless)
}

spotless {
    kotlin {
        target("src/*/kotlin/**/*.kt")
        ktfmt(libs.versions.ktfmt.get()).kotlinlangStyle()
    }
    kotlinGradle {
        target("*.gradle.kts")
        ktfmt(libs.versions.ktfmt.get()).kotlinlangStyle()
    }
}

// The version comes from the release tag (android-vX.Y.Z, through QUIRE_VERSION).
val appVersion =
    providers
        .gradleProperty("quire.version")
        .orElse(providers.environmentVariable("QUIRE_VERSION"))
        .filter { it.isNotEmpty() }
        .map { it.removePrefix("android-v").removePrefix("v") }
        .getOrElse("0.1.0")
val appVersionCode =
    appVersion
        .split(".")
        .map { it.toInt() }
        .let { (major, minor, patch) ->
            require(minor < 100 && patch < 100) { "every part of the version must be below 100" }
            major * 10000 + minor * 100 + patch
        }

android {
    namespace = "at.stefl.quire"
    compileSdk = 37

    defaultConfig {
        applicationId = "at.stefl.quire"
        minSdk = 28
        targetSdk = 37
        versionCode = appVersionCode
        versionName = appVersion
        // The store screenshots (ScreenshotTests in src/androidTest/).
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // OpenCV and Tesseract are native: one APK per ABI keeps each small. Phones are arm64 or (old)
    // armv7; x86_64 is for the emulator. Google Play gets the app bundle; the GitHub release also
    // gets the universal APK, because the APKs of the ABIs share one version code. A build of the
    // app bundle has no splits: the Android Gradle Plugin cannot shrink the resources of both.
    val buildsBundle =
        gradle.startParameter.taskNames.any { it.contains("bundle", ignoreCase = true) }
    splits {
        abi {
            isEnable = !buildsBundle
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = true
        }
    }

    // The upload key of Google Play, from the environment (android-release.yml). Without it, a
    // release build is unsigned.
    val keystoreFile = providers.environmentVariable("QUIRE_KEYSTORE_FILE").orNull
    signingConfigs {
        if (keystoreFile != null) {
            create("release") {
                storeFile = file(keystoreFile)
                storePassword = providers.environmentVariable("QUIRE_KEYSTORE_PASSWORD").get()
                keyAlias = providers.environmentVariable("QUIRE_KEY_ALIAS").get()
                keyPassword = providers.environmentVariable("QUIRE_KEY_PASSWORD").get()
            }
        }
    }

    buildTypes {
        release {
            if (keystoreFile != null) signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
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

    // The OCR models are stored as they are; compressing them gains little and costs a copy.
    androidResources { noCompress += "traineddata" }

    lint {
        abortOnError = true
        warningsAsErrors = true
        // A newer dependency or Gradle is not a defect of this code.
        disable += "GradleDependency"
        disable += "NewerVersionAvailable"
        disable += "AndroidGradlePluginVersion"
    }
}

/**
 * Downloads the OCR models of tessdata_fast (Apache 2.0) at a pinned commit and checks them against
 * their SHA-256 sums. They go into generated assets (`tessdata/<language>.traineddata`) and are
 * never committed.
 */
abstract class DownloadTessdata : DefaultTask() {
    @get:Input abstract val commit: Property<String>

    /** The language codes and the SHA-256 sums of their models. */
    @get:Input abstract val sha256: MapProperty<String, String>

    @get:OutputDirectory abstract val outputDir: DirectoryProperty

    @TaskAction
    fun download() {
        val dir = outputDir.get().asFile.resolve("tessdata").apply { mkdirs() }
        for ((language, expected) in sha256.get()) {
            val url =
                "https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/" +
                    "${commit.get()}/$language.traineddata"
            val bytes = URI(url).toURL().openStream().use { it.readBytes() }
            val actual =
                MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") {
                    "%02x".format(it)
                }
            check(actual == expected) { "$url has the SHA-256 $actual, not $expected" }
            dir.resolve("$language.traineddata").writeBytes(bytes)
        }
    }
}

val downloadTessdata =
    tasks.register<DownloadTessdata>("downloadTessdata") {
        commit = "87416418657359cb625c412a48b6e1d6d41c29bd"
        sha256 =
            mapOf(
                "eng" to "7d4322bd2a7749724879683fc3912cb542f19906c83bcc1a52132556427170b2",
                "deu" to "19d219bbb6672c869d20a9636c6816a81eb9a71796cb93ebe0cb1530e2cdb22d",
            )
        outputDir = layout.buildDirectory.dir("generated/tessdata")
    }

androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(
            downloadTessdata,
            DownloadTessdata::outputDir,
        )
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.icons)
    implementation(libs.activity.compose)
    implementation(libs.androidx.core)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.camerax.core)
    implementation(libs.camerax.camera2)
    implementation(libs.camerax.lifecycle)
    implementation(libs.camerax.view)
    implementation(libs.androidx.fragment)
    implementation(libs.work.runtime)
    implementation(libs.datastore.preferences)
    implementation(libs.documentfile)
    implementation(libs.okhttp)
    implementation(libs.opencv)
    implementation(libs.tesseract)

    testImplementation(libs.junit)
    testImplementation(libs.pdfbox)

    androidTestImplementation(libs.junit)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.junit)
}

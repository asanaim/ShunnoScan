import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.shunnoscan.app"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        // Unchanged from v2.x so existing installs upgrade in place and keep their library.
        applicationId = "com.shunnoscan.app"
        minSdk = 24
        targetSdk = 36
        versionCode = 7
        versionName = "3.0.0"
        // Tesseract4Android ships arm64-v8a, armeabi-v7a, x86 and x86_64; 64-bit ARM covers
        // current phones. Remove the filter to support older 32-bit devices (APK grows ~4 MB).
        ndk { abiFilters += listOf("arm64-v8a") }
    }

    buildFeatures {
        buildConfig = true
    }

    // The UI is English; keep library strings (Play services prompts) for English and Bangla only.
    androidResources {
        localeFilters += listOf("en", "bn")
    }

    // Release signing comes from environment variables or an untracked keystore.properties;
    // without them the release APK is built unsigned. See docs/DEPLOYMENT.md.
    val keystoreProps = rootProject.file("keystore.properties").takeIf { it.exists() }?.let { f ->
        Properties().apply { f.inputStream().use { load(it) } }
    }
    fun signingValue(key: String, env: String): String? = System.getenv(env) ?: keystoreProps?.getProperty(key)
    val storePath = signingValue("storeFile", "SHUNNO_KEYSTORE")
    signingConfigs {
        if (storePath != null) {
            create("release") {
                storeFile = file(storePath)
                storePassword = signingValue("storePassword", "SHUNNO_KEYSTORE_PASSWORD")
                keyAlias = signingValue("keyAlias", "SHUNNO_KEY_ALIAS")
                keyPassword = signingValue("keyPassword", "SHUNNO_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        // Same shrunk code and size as release, signed with the local debug key so testers can
        // install it without the release keystore. Separate app id: it installs beside release.
        create("preview") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            applicationIdSuffix = ".preview"
            versionNameSuffix = "-preview"
            matchingFallbacks += listOf("release")
        }
    }

    packaging {
        // Compressed native libraries: smaller download, extracted once at install time.
        jniLibs.useLegacyPackaging = true
        dex.useLegacyPackaging = true
        resources.excludes += setOf("/META-INF/**", "kotlin/**", "DebugProbesKt.bin", "kotlin-tooling-metadata.json")
    }

    lint {
        abortOnError = true
        checkReleaseBuilds = true
        warningsAsErrors = false
        disable += setOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion", "OldTargetApi")
    }

    testOptions {
        unitTests.isReturnDefaultValues = false
        unitTests.isIncludeAndroidResources = true
    }
}

kotlin { jvmToolchain(21) }

// The bundled Tesseract models are not committed (see .gitignore); fail early with a clear message.
val checkTessdata by tasks.registering {
    val dir = layout.projectDirectory.dir("src/main/assets/tessdata")
    doLast {
        val missing = listOf("eng.traineddata", "ben.traineddata").filter { !dir.file(it).asFile.isFile }
        if (missing.isNotEmpty()) {
            throw GradleException("Missing bundled OCR models $missing. Run: ./scripts/fetch-tessdata.sh")
        }
    }
}
tasks.named("preBuild") { dependsOn(checkTessdata) }

dependencies {
    // Deliberately minimal: no AndroidX UI, Compose or coroutines. The interface is plain
    // platform Views; these three libraries provide scanning and OCR only.
    implementation(libs.mlkit.document.scanner)
    implementation(libs.mlkit.text.recognition)
    implementation(libs.tesseract.openmp)
    testImplementation(libs.junit)
    // JVM Android runtime for Activity, provider and database tests (test only, not packaged).
    testImplementation(libs.robolectric)
}

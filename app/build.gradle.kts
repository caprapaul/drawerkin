plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.roborazzi)
}

val releaseSigningVars = listOf(
    "DRAWERKIN_KEYSTORE",
    "DRAWERKIN_KEYSTORE_PASSWORD",
    "DRAWERKIN_KEY_ALIAS",
    "DRAWERKIN_KEY_PASSWORD",
)
val releaseSigningEnv = releaseSigningVars.associateWith {
    providers.environmentVariable(it).orElse("").get()
}
val releaseSigningMissing = releaseSigningEnv.filterValues { it.isEmpty() }.keys
val releaseSigningComplete = releaseSigningMissing.isEmpty()
if (!releaseSigningComplete && releaseSigningMissing.size < releaseSigningVars.size) {
    throw GradleException(
        "Release signing needs all of ${releaseSigningVars.joinToString()}; " +
            "missing or empty: ${releaseSigningMissing.joinToString()}",
    )
}
if (releaseSigningComplete && !file(releaseSigningEnv.getValue("DRAWERKIN_KEYSTORE")).isFile) {
    throw GradleException(
        "DRAWERKIN_KEYSTORE points at no file: ${releaseSigningEnv.getValue("DRAWERKIN_KEYSTORE")}",
    )
}

android {
    namespace = "com.paul.launcher"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.caprapaul.drawerkin"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
    }

    signingConfigs {
        if (releaseSigningComplete) {
            create("release") {
                storeFile = file(releaseSigningEnv.getValue("DRAWERKIN_KEYSTORE"))
                storePassword = releaseSigningEnv.getValue("DRAWERKIN_KEYSTORE_PASSWORD")
                keyAlias = releaseSigningEnv.getValue("DRAWERKIN_KEY_ALIAS")
                keyPassword = releaseSigningEnv.getValue("DRAWERKIN_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            // The release key when all four DRAWERKIN_* variables are set (a partial set fails
            // the configuration, so CI never publishes a debug-signed APK). With none set, the
            // debug key: local installs only, no keystore needed, not a distributable signature.
            signingConfig = signingConfigs.getByName(if (releaseSigningComplete) "release" else "debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        warningsAsErrors = true
        // Version checks stay in the report for the bump-everything epic, but a new release must not fail the gate.
        informational += setOf("NewerVersionAvailable", "GradleDependency", "AndroidGradlePluginVersion", "OldTargetApi")
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        // Test JVMs default to a 512m heap, too small for Robolectric's android-all jars.
        unitTests.all {
            it.maxHeapSize = "2g"
            it.jvmArgs("-XX:MaxMetaspaceSize=1g")
            // DocsDemoSettingsTest reads this fixture; track it so editing it re-runs the test.
            it.inputs.file("../scripts/docs-demo-settings.json")
        }
    }

    buildFeatures {
        compose = true
    }
}

kotlin {
    jvmToolchain(17)
    compilerOptions {
        allWarningsAsErrors.set(true)
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)

    debugImplementation(libs.androidx.compose.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
}

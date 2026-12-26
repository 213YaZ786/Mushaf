plugins {
    // AGP 9 compiles Kotlin itself (built-in Kotlin), so no kotlin-android here.
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    // Every page drawn on the JVM and compared.
    // https://raw.githubusercontent.com/takahirom/roborazzi/main/README.md#roborazzi
    alias(libs.plugins.roborazzi)
}

android {
    namespace = "org.mushaf.app"
    // Compose 1.13 and Material 3 1.5 need API 37.1 or newer: AGP 9's compileSdk spec with its minor level.
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "org.mushaf.app"
        minSdk = 31
        targetSdk = 37
        versionCode = 20261200
        versionName = "2026.12.0"
        // The speech recogniser's engine (whisper.cpp), for the phones of today and the emulator.
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
        externalNativeBuild {
            cmake {
                arguments += listOf("-DANDROID_STL=c++_static", "-DCMAKE_BUILD_TYPE=Release")
            }
        }
    }

    ndkVersion = "25.1.8937393"

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
        }
    }

    signingConfigs {
        create("release") {
            val storeFilePath = providers.gradleProperty("mushaf.storeFile").orNull
            if (storeFilePath != null) {
                storeFile = file(storeFilePath)
                storePassword = providers.gradleProperty("mushaf.storePassword").orNull
                keyAlias = providers.gradleProperty("mushaf.keyAlias").orNull
                keyPassword = providers.gradleProperty("mushaf.keyPassword").orNull
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            // Only attached when the signing properties are supplied, so a
            // local build without a keystore still produces an unsigned APK.
            if (providers.gradleProperty("mushaf.storeFile").isPresent) {
                signingConfig = signingConfigs.getByName("release")
            }
            isMinifyEnabled = false
            isShrinkResources = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    androidResources {
        // Android 13 and later list the app's languages in the phone's settings.
        generateLocaleConfig = true
        // The Quran text and fonts are read as they are; compressing them
        // again saves little and slows every page opened.
        noCompress += listOf("ttf")
    }

    // Robolectric's setup (https://robolectric.org/getting-started/), with its JDK 17+ opens, as Dialer's app/build.gradle.kts.
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            isReturnDefaultValues = true
            all {
                // The pictures' glass: https://raw.githubusercontent.com/takahirom/roborazzi/main/README.md#L2338-L2356
                it.systemProperties["robolectric.pixelCopyRenderMode"] = "hardware"
                it.maxHeapSize = "4096m"
                // A run that only writes the findings never stands for one that fails on them.
                // https://docs.gradle.org/current/userguide/incremental_build.html#sec:task_input_output_runtime_api
                it.inputs.property("screenChecks", providers.environmentVariable("SCREEN_CHECKS").orElse(""))
                it.jvmArgs(
                    "--add-opens=java.base/java.lang=ALL-UNNAMED",
                    "--add-opens=java.base/java.util=ALL-UNNAMED",
                    "--add-opens=java.base/java.io=ALL-UNNAMED",
                    "--add-opens=java.base/java.net=ALL-UNNAMED",
                    "--add-opens=java.base/java.security=ALL-UNNAMED",
                    "--add-opens=java.base/java.text=ALL-UNNAMED",
                    "--add-opens=java.base/jdk.internal.access=ALL-UNNAMED",
                    "--add-opens=java.desktop/java.awt.font=ALL-UNNAMED",
                    "--add-opens=jdk.compiler/com.sun.tools.javac.api=ALL-UNNAMED"
                )
            }
        }
    }

    packaging {
        resources.excludes += setOf(
            "/META-INF/{AL2.0,LGPL2.1}",
            "/META-INF/INDEX.LIST",
            "/META-INF/DEPENDENCIES"
        )
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    // ProcessLifecycleOwner: the update installs when the user leaves the app.
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.graphics.shapes)
    implementation(libs.androidx.navigation.compose)

    implementation(libs.media3.exoplayer)
    // Playback in the background with its notification. Its version is the
    // catalogue's media3, so the shared catalogue needs no entry of its own.
    implementation("androidx.media3:media3-session:${libs.versions.media3.get()}")
    implementation(libs.androidx.work.runtime)
    // Home-screen widgets (Jetpack Glance, Google).
    implementation("androidx.glance:glance-appwidget:1.2.0")
    implementation("androidx.glance:glance-material3:1.2.0")
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.koin.android)
    implementation(libs.koin.compose)

    // Guava comes in transitively at 33.3.1-android (GHSA-xxph-c9ww-hj94): forced to the fixed release
    // with a dependency constraint (https://docs.gradle.org/current/userguide/dependency_constraints.html).
    constraints {
        implementation("com.google.guava:guava:33.8.0-android") {
            because("GHSA-xxph-c9ww-hj94")
        }
    }

    debugImplementation(libs.androidx.compose.ui.tooling)
    testImplementation(libs.junit)
    // The stores, the player and the service run on the JVM with Robolectric (https://robolectric.org/getting-started/),
    // as Dialer's and Contacts' tests.
    testImplementation(libs.robolectric)
    testImplementation("androidx.test.ext:junit:1.3.0")
    // The pages' pictures: https://raw.githubusercontent.com/takahirom/roborazzi/main/README.md#roborazzi-compose
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}

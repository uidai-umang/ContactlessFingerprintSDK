import com.android.build.api.variant.BuildConfigField
import java.util.Properties
import com.google.protobuf.gradle.id

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.chaquopy)
    alias(libs.plugins.navigation.safeargs)
    alias(libs.plugins.dagger.hilt)
    alias(libs.plugins.kotlin.ksp)
    alias(libs.plugins.protobuf)
    id("maven-publish")
}

android {
    namespace = "app.gov.uidai.capture"
    compileSdk = 37

    defaultConfig {
        minSdk = 28

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        consumerProguardFiles("consumer-rules.pro")

        ndk {
            //noinspection ChromeOsAbiSupport
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/jni/CMakeLists.txt")
            version = "3.22.1" // Use a version you have installed
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    buildFeatures {
        viewBinding = true
        buildConfig = true
        compose = true
    }

    publishing {
        singleVariant("release")
        singleVariant("debug")
    }

    sourceSets {
        getByName("debug") {
            java.srcDir("build/generated/java/generateDebugProto/java")
        }
        getByName("release") {
            java.srcDir("build/generated/java/generateReleaseProto/java")
        }
    }
}

protobuf {
    protoc {
        artifact = "com.google.protobuf:protoc:4.29.3"
    }
    generateProtoTasks {
        all().forEach { task ->
            task.builtins {
                id("java") {
                    option("lite")
                }
            }
        }
    }
}

// BACKEND_URL comes from local.properties per build type (BACKEND_URL_DEBUG /
// BACKEND_URL_RELEASE). Resolved lazily so only the variant being built needs its key.
val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

androidComponents {
    // AGP 9 only creates unit tests for debug in a library. Release gets them too, so
    // src/testRelease can check release-only bindings (e.g. no debug fake PID auth).
    beforeVariants(selector().withBuildType("release")) { variantBuilder ->
        (variantBuilder as? com.android.build.api.variant.HasHostTestsBuilder)
            ?.hostTests?.get(com.android.build.api.variant.HostTestBuilder.UNIT_TEST_TYPE)
            ?.enable = true
    }
    onVariants { variant ->
//        val key = "BACKEND_URL_${variant.buildType.orEmpty().uppercase()}"
        val key = "BACKEND_URL"
        listOf("FACE_TEST_UID").forEach { key ->
            variant.buildConfigFields?.put(
                key,
                providers.provider {
                    val value = if (variant.buildType == "debug") localProperties.getProperty(key).orEmpty() else ""
                    BuildConfigField("String", "\"$value\"", null)
                }
            )
        }
        // FaceAuth AUA config, read only by FaceAuthEnvironmentConfig. Each build type gets its own
        // pair (debug -> _STAGING, release -> _PROD); the other pair stays "". "" if missing.
        val faceAuaEnv = if (variant.buildType == "release") "PROD" else "STAGING"
        listOf("FACE_AUA_CODE", "FACE_AUA_PRIVATE_KEY").forEach { base ->
            listOf("STAGING", "PROD").forEach { env ->
                val name = "${base}_$env"
                variant.buildConfigFields?.put(
                    name,
                    providers.provider {
                        val value = if (env == faceAuaEnv) localProperties.getProperty(name).orEmpty().trim() else ""
                        BuildConfigField("String", "\"$value\"", null)
                    }
                )
            }
        }
        // FACE_SDK_ENV: FaceAuth SDK environment for debug builds (STAGING / PRE_PROD / PROD,
        // default STAGING). Release always uses PROD, so it gets "".
        variant.buildConfigFields?.put(
            "FACE_SDK_ENV",
            providers.provider {
                val env = if (variant.buildType == "debug") {
                    localProperties.getProperty("FACE_SDK_ENV")?.trim()?.uppercase()?.takeIf { it.isNotEmpty() } ?: "STAGING"
                } else ""
                if (env.isNotEmpty() && env !in listOf("STAGING", "PRE_PROD", "PROD")) {
                    throw GradleException("FACE_SDK_ENV in local.properties must be STAGING, PRE_PROD or PROD (was $env).")
                }
                BuildConfigField("String", "\"$env\"", null)
            }
        )
        variant.buildConfigFields?.put(
            "BACKEND_URL",
            providers.provider {
                val url = localProperties.getProperty(key)?.takeIf { it.isNotBlank() }
                    ?: throw GradleException(
                        "Missing $key in local.properties (needed for the ${variant.name} BACKEND_URL buildConfigField)."
                    )
                BuildConfigField("String", "\"$url\"", null)
            }
        )
    }
}

configurations.all {
    resolutionStrategy {
        force("androidx.compose.foundation:foundation:1.7.6")   // matches compose-bom 2024.12.01
        force("androidx.compose.foundation:foundation-android:1.7.6")
    }
}

chaquopy {
    defaultConfig {
        pip {
            install("numpy")
            install("pillow")
            install("opencv-python-headless")
        }
    }
}

dependencies {

    // Firebase
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.crashlytics)

    // Camera 2
    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)

    // Dagger Hilt
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    // Navigation
    implementation(libs.androidx.navigation.fragment.ktx)
    implementation(libs.androidx.navigation.ui.ktx)

    // TFLite
    implementation(libs.tensorflow.lite)
    implementation(libs.tensorflow.lite.support)
    implementation(libs.tensorflow.lite.gpu)
    implementation(libs.tensorflow.lite.gpu.api)

    // Preference
    implementation(libs.androidx.preference.ktx)

    // MediaPipe
    implementation(libs.tasks.vision)

    // Material 3
    implementation(libs.androidx.material3)

    // Gson
    implementation(libs.gson)

    // Kotlin Reflect
    implementation(libs.kotlinreflect)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.lifecycle.livedata.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.fragment.ktx)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.ui.tooling)
    implementation(libs.androidx.foundation)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)

    implementation(libs.androidx.hilt)

    // Registration flow
    implementation(libs.androidx.hilt.common)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.hilt.work)
    implementation(libs.workmanager)

    // Room
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    // Retrofit / OkHttp
    implementation(libs.retrofit)
    implementation(libs.retrofit.gson)
    implementation(platform(libs.okhttp.bom))
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging)

    implementation("dev.keiji.jp2:jp2-android:1.0.5")
    implementation(libs.commons.codec)
    implementation(libs.coil.compose)

    // Chucker
    debugImplementation(libs.chucker.debug)
    releaseImplementation(libs.chucker.release)

    implementation(libs.firebase.remote.config)

    // Lottie (slap hand-guide animation)
    implementation(libs.lottie.compose)

    implementation(libs.androidx.security.crypto)
    implementation(libs.protobuf.javalite)
    implementation(libs.play.integrity)

    // UIDAI FaceAuth SDK (GitHub Packages, see settings.gradle.kts)
    implementation("com.uidai.faceauth:face-auth-sdk:1.2.4")
}

afterEvaluate {
    publishing {
        publications {
            register<MavenPublication>("release") {
                from(components["release"])
                artifactId = "capture"
            }
            register<MavenPublication>("debug") {
                from(components["debug"])
                artifactId = "capture"
            }
        }
    }
}
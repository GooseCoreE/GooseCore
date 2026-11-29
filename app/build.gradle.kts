@file:Suppress("UnstableApiUsage")

import java.security.MessageDigest
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.google.services)
    alias(libs.plugins.ksp)
}

val localProperties = Properties().apply {
    val propertiesFile = rootProject.file("local.properties")
    if (propertiesFile.isFile) {
        propertiesFile.inputStream().use(::load)
    }
}

fun localProperty(name: String): String? = localProperties.getProperty(name)?.takeIf { it.isNotBlank() }

fun buildConfigString(value: String): String = "\"" + value
    .replace("\\", "\\\\")
    .replace("\"", "\\\"") + "\""

fun sha256Hex(value: String): String = MessageDigest.getInstance("SHA-256")
    .digest(value.toByteArray(Charsets.UTF_8))
    .joinToString("") { byte -> "%02x".format(byte.toInt() and 0xFF) }

val feedbackEndpoint = localProperty("goosecorex.feedback.endpoint").orEmpty()
val feedbackApiKey = localProperty("goosecorex.feedback.apiKey").orEmpty()
val goosecoreCmakeVersion = "3.30.5"
val goosecoreNdkVersion = "29.0.14206865"
val featureKey = localProperty("goosecorex.features.key").orEmpty()
val featureKeyDigest = localProperty("goosecorex.features.key")
    ?.let { sha256Hex("goosecorex-features-v1:$it") }
    .orEmpty()
val catalogWorkerUrl = localProperty("goosecorex.catalog.workerUrl")
    ?: "https://goosecore-catalog.kyivstar19971502.workers.dev"
val multiplayerSignalingUrl = "https://goosecore-multiplayer.kyivstar19971502.workers.dev"
val multiplayerClientCode = "gcr-mp-v1-7H4K9M2Q"
val discordApplicationId = "1536775623287115786"
val discordSdkDirectory = (
    providers.gradleProperty("goosecorex.discord.sdkDir").orNull
        ?: localProperty("goosecorex.discord.sdkDir")
        ?: providers.environmentVariable("DISCORD_SDK_DIR").orNull
    )
    ?.let(::file)
    ?.takeIf { sdkDir ->
        sdkDir.resolve("include/discordpp.h").isFile &&
            sdkDir.resolve("arm64-v8a/libdiscord_partner_sdk.so").isFile &&
            sdkDir.resolve("discord_partner_sdk.aar").isFile
    }

val releaseStoreFilePath = localProperty("goosecorex.release.storeFile")
val releaseStorePassword = localProperty("goosecorex.release.storePassword")
val releaseKeyAlias = localProperty("goosecorex.release.keyAlias")
val releaseKeyPassword = localProperty("goosecorex.release.keyPassword")
val releaseSigningConfigured = listOf(
    releaseStoreFilePath,
    releaseStorePassword,
    releaseKeyAlias,
    releaseKeyPassword
).all { it != null }

android {
    namespace = "com.goosecoree.goosecore"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }
    ndkVersion = goosecoreNdkVersion

    defaultConfig {
        applicationId = "com.goosecoree.goosecore"
        minSdk = 26
        targetSdk = 37
        versionCode = 58
        versionName = "0.2.0"

        buildConfigField("String", "FEEDBACK_ENDPOINT", buildConfigString(feedbackEndpoint))
        buildConfigField("String", "FEEDBACK_API_KEY", buildConfigString(feedbackApiKey))
        buildConfigField("String", "FEATURE_KEY", buildConfigString(featureKey))
        buildConfigField("String", "FEATURE_KEY_DIGEST", buildConfigString(featureKeyDigest))
        buildConfigField("String", "CATALOG_WORKER_URL", buildConfigString(catalogWorkerUrl))
        buildConfigField("String", "MULTIPLAYER_SIGNALING_URL", buildConfigString(multiplayerSignalingUrl))
        buildConfigField("String", "MULTIPLAYER_CLIENT_CODE", buildConfigString(multiplayerClientCode))
        buildConfigField("long", "DISCORD_APPLICATION_ID", "${discordApplicationId}L")
        buildConfigField("boolean", "DISCORD_SDK_AVAILABLE", (discordSdkDirectory != null).toString())
        manifestPlaceholders["discordSdkAvailable"] = (discordSdkDirectory != null).toString()

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        ndk {
            //noinspection ChromeOsAbiSupport
            abiFilters += "arm64-v8a"
        }
        externalNativeBuild {
            cmake {
                cppFlags += "-std=c++23"
                arguments += "-DANDROID_STL=c++_shared"
                discordSdkDirectory?.let { arguments += "-DDISCORD_SDK_DIR=${it.absolutePath}" }
            }
        }
    }

    signingConfigs {
        if (releaseSigningConfigured) {
            create("release") {
                storeFile = rootProject.file(releaseStoreFilePath!!)
                storePassword = releaseStorePassword!!
                keyAlias = releaseKeyAlias!!
                keyPassword = releaseKeyPassword!!
            }
        }
    }

    buildTypes {
        debug {
            externalNativeBuild {
                cmake {
                    cFlags += "-O3"
                    cppFlags += "-O3"
                }
            }
        }
        release {
            if (releaseSigningConfigured) {
                signingConfig = signingConfigs.getByName("release")
            }
            externalNativeBuild {
                cmake {
                    arguments += listOf(
                        "-DCMAKE_C_FLAGS_RELWITHDEBINFO=-O3 -g -DNDEBUG",
                        "-DCMAKE_CXX_FLAGS_RELWITHDEBINFO=-O3 -g -DNDEBUG"
                    )
                }
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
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
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = goosecoreCmakeVersion
        }
    }
    sourceSets {
        getByName("main") {
            jniLibs.directories.add(
                layout.buildDirectory.dir("generated/page-size-jni-libs").get().asFile.absolutePath
            )
        }
    }
    packaging {
        jniLibs {
            useLegacyPackaging = false
            pickFirsts += "**/libc++_shared.so"
            discordSdkDirectory?.let { pickFirsts += "**/libdiscord_partner_sdk.so" }
        }
    }
    discordSdkDirectory?.let { sdkDir -> sourceSets["main"].jniLibs.directories.add(sdkDir.absolutePath) }
    bundle {
        language {
            enableSplit = false
        }
    }
    lint {
        lintConfig = file("lint.xml")
    }
}

// GCR bakes the host page size into its fastmem implementation and code cache,
// so Android needs two native cores. AGP builds the normal 4 KiB core above; these tasks
// build the 16 KiB core in an isolated CMake tree and expose it as generated jniLibs
// before packaging, keeping the APK compatible with both page sizes.
val androidSdkPath = localProperty("sdk.dir")
    ?: providers.environmentVariable("ANDROID_SDK_ROOT").orNull
    ?: providers.environmentVariable("ANDROID_HOME").orNull
    ?: error("Android SDK path is missing. Set sdk.dir in local.properties.")
val androidSdkDirectory = file(androidSdkPath)
val androidNdkDirectory = androidSdkDirectory.resolve("ndk/$goosecoreNdkVersion")
val hostExecutableSuffix = if (
    System.getProperty("os.name").startsWith("Windows", ignoreCase = true)
) ".exe" else ""
val cmakeExecutable = androidSdkDirectory.resolve(
    "cmake/$goosecoreCmakeVersion/bin/cmake$hostExecutableSuffix"
)
val ninjaExecutable = androidSdkDirectory.resolve(
    "cmake/$goosecoreCmakeVersion/bin/ninja$hostExecutableSuffix"
)
val secondary16kBuildDirectory = layout.buildDirectory.dir("native-secondary/16k/arm64-v8a")
val secondary16kObjectDirectory = layout.buildDirectory.dir("native-secondary/16k/obj/arm64-v8a")
val secondary16kCore = secondary16kObjectDirectory.map { it.file("libgoosecore_jni_16k.so") }
// GCR forces its own output into the CMake binary dir; the 16 KiB build
// renames the core library so both page-size variants can be packaged together.
val secondary16kGcrCore =
    secondary16kBuildDirectory.map { it.file("libgcr_android_16k.so") }
val generated16kJniDirectory = layout.buildDirectory.dir("generated/page-size-jni-libs/arm64-v8a")

val configureGoosecore16k = tasks.register<Exec>("configureGoosecore16k") {
    group = "build"
    description = "Configures the secondary 16 KiB Android emulator core."
    mustRunAfter(tasks.withType(com.android.build.gradle.tasks.ExternalNativeBuildJsonTask::class.java))
    inputs.files(fileTree("src/main/cpp") {
        include("**/CMakeLists.txt", "**/*.cmake")
    })
    inputs.files(fileTree("../../core/gcr") {
        include("**/CMakeLists.txt", "**/*.cmake")
    })
    inputs.property("cmakeVersion", goosecoreCmakeVersion)
    inputs.property("ndkVersion", goosecoreNdkVersion)
    inputs.property("androidSdkPath", androidSdkDirectory.absolutePath)
    outputs.file(secondary16kBuildDirectory.map { it.file("CMakeCache.txt") })

    commandLine(
        cmakeExecutable.absolutePath,
        "-S", file("src/main/cpp").absolutePath,
        "-B", secondary16kBuildDirectory.get().asFile.absolutePath,
        "-G", "Ninja",
        "-DCMAKE_SYSTEM_NAME=Android",
        "-DCMAKE_EXPORT_COMPILE_COMMANDS=ON",
        "-DCMAKE_SYSTEM_VERSION=26",
        "-DANDROID_PLATFORM=android-26",
        "-DANDROID_ABI=arm64-v8a",
        "-DCMAKE_ANDROID_ARCH_ABI=arm64-v8a",
        "-DANDROID_NDK=${androidNdkDirectory.absolutePath}",
        "-DCMAKE_ANDROID_NDK=${androidNdkDirectory.absolutePath}",
        "-DCMAKE_TOOLCHAIN_FILE=${androidNdkDirectory.resolve("build/cmake/android.toolchain.cmake").absolutePath}",
        "-DCMAKE_MAKE_PROGRAM=${ninjaExecutable.absolutePath}",
        "-DCMAKE_LIBRARY_OUTPUT_DIRECTORY=${secondary16kObjectDirectory.get().asFile.absolutePath}",
        "-DCMAKE_RUNTIME_OUTPUT_DIRECTORY=${secondary16kObjectDirectory.get().asFile.absolutePath}",
        "-DANDROID=true",
        "-DCMAKE_BUILD_TYPE=RelWithDebInfo",
        "-DANDROID_STL=c++_shared",
        "-DCMAKE_TRY_COMPILE_TARGET_TYPE=STATIC_LIBRARY",
        "-DCMAKE_C_FLAGS_RELWITHDEBINFO=-O3 -g -DNDEBUG",
        "-DCMAKE_CXX_FLAGS_RELWITHDEBINFO=-O3 -g -DNDEBUG",
        "-DGOOSECORE_HOST_PAGE_SIZE=16384",
        "-DGOOSECORE_NATIVE_LIBRARY_NAME=goosecore_jni_16k"
    )
}

val buildGoosecore16k = tasks.register<Exec>("buildGoosecore16k") {
    group = "build"
    description = "Builds the secondary 16 KiB Android emulator core."
    dependsOn(configureGoosecore16k)
    outputs.file(secondary16kCore)
    outputs.file(secondary16kGcrCore)
    outputs.upToDateWhen { false }
    commandLine(
        cmakeExecutable.absolutePath,
        "--build", secondary16kBuildDirectory.get().asFile.absolutePath,
        "--target", "goosecore_jni"
    )
    doLast {
        val missing = outputs.files.files.filterNot { it.isFile }
        check(missing.isEmpty()) {
            "The 16 KiB emulator outputs were not produced: $missing"
        }
    }
}

val stageGoosecore16k = tasks.register<Copy>("stageGoosecore16k") {
    group = "build"
    description = "Stages the 16 KiB core for standard APK and AAB packaging."
    dependsOn(buildGoosecore16k)
    from(secondary16kCore, secondary16kGcrCore)
    into(generated16kJniDirectory)
}

tasks.matching { it.name == "mergeReleaseJniLibFolders" || it.name == "mergeDebugJniLibFolders" }.configureEach {
    dependsOn(stageGoosecore16k)
}

dependencies {
    val composeBom = platform(libs.androidx.compose.bom)
    implementation(project(":native-ui:android"))
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services)
    implementation(libs.google.identity)
    implementation(libs.google.auth)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(composeBom)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.documentfile)
    implementation(libs.androidx.fragment)
    implementation(libs.google.play.billing)
    implementation(libs.google.play.review)
    implementation(libs.google.play.review.ktx)
    implementation(libs.google.play.age.signals)
    implementation(libs.androidx.work.runtime)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.androidx.browser)
    implementation(libs.android.youtube.player.core)
    ksp(libs.androidx.room.compiler)
    discordSdkDirectory?.let { sdkDir ->
        implementation(files(sdkDir.resolve("discord_partner_sdk.aar")))
    }
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.analytics)
    implementation(libs.firebase.firestore)
    implementation(libs.firebase.auth)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.json)
    androidTestImplementation(composeBom)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

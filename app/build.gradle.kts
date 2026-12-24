// AGP's current native-build and bundle DSL is annotated @Incubating.
@file:Suppress("UnstableApiUsage")

import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.google.services)
    alias(libs.plugins.ksp)
}

// The Firebase configuration is not in git. Only an explicit debug build may go on without it;
// everything else, including a plain "assemble" or "build", still fails.
val requestedTasks = gradle.startParameter.taskNames
if (requestedTasks.any { it.contains("debug", ignoreCase = true) } &&
    requestedTasks.none { it.contains("release", ignoreCase = true) || it.contains("bundle", ignoreCase = true) }
) {
    googleServices {
        missingGoogleServicesStrategy =
            com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy.WARN
    }
    // The plugin generates this from the configuration; empty means "Google sign-in not configured".
    if (!file("google-services.json").exists()) {
        android.buildFeatures.resValues = true
        android.defaultConfig.resValue("string", "default_web_client_id", "")
    }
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

val feedbackEndpoint = localProperty("emucorex.feedback.endpoint").orEmpty()
val feedbackApiKey = localProperty("emucorex.feedback.apiKey").orEmpty()
val multiplayerSignalingUrl = "https://emucorex-multiplayer.kyivstar19971502.workers.dev"
val multiplayerClientCode = "ecx-mp-v1-7H4K9M2Q"
val discordApplicationId = "1536775623287115786"
val discordSdkDirectory = (
    providers.gradleProperty("emucorex.discord.sdkDir").orNull
        ?: localProperty("emucorex.discord.sdkDir")
        ?: providers.environmentVariable("DISCORD_SDK_DIR").orNull
    )
    ?.let(::file)
    ?.takeIf { sdkDir ->
        sdkDir.resolve("include/discordpp.h").isFile &&
            sdkDir.resolve("arm64-v8a/libdiscord_partner_sdk.so").isFile &&
            sdkDir.resolve("discord_partner_sdk.aar").isFile
    }

val releaseStoreFilePath = localProperty("emucoreh.release.storeFile")
val releaseStorePassword = localProperty("emucoreh.release.storePassword")
val releaseKeyAlias = localProperty("emucoreh.release.keyAlias")
val releaseKeyPassword = localProperty("emucoreh.release.keyPassword")
val releaseSigningConfigured = listOf(
    releaseStoreFilePath,
    releaseStorePassword,
    releaseKeyAlias,
    releaseKeyPassword
).all { it != null }

android {
    namespace = "com.sbro.emucoreh"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }
    ndkVersion = "29.0.14206865"

    defaultConfig {
        applicationId = "com.sbro.emucoreh"
        minSdk = 26
        targetSdk = 37
        versionCode = 48
        versionName = "0.1.9"

        buildConfigField("String", "FEEDBACK_ENDPOINT", buildConfigString(feedbackEndpoint))
        buildConfigField("String", "FEEDBACK_API_KEY", buildConfigString(feedbackApiKey))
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
            // The emulator core is performance-sensitive even when the
            // Android frontend is debuggable. Keep symbols and assertions,
            // but do not run the complete native machine at Clang's implicit
            // -O0 when launching it from Android Studio.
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
            isDebuggable = false
            isJniDebuggable = false
            // AGP configures CMake with CMAKE_BUILD_TYPE=RelWithDebInfo, whose
            // default flags are "-O2 -g -DNDEBUG" and are appended after any -O3
            // given through cFlags/cppFlags, so that -O2 would win. Replace the
            // RelWithDebInfo flags outright to keep symbols but compile the
            // emulator core at the same -O3 as the debug build.
            //
            // Overriding -DCMAKE_BUILD_TYPE=Release would also enable the
            // core's LTO block, but full LTO across the whole vendored machine
            // is a large build-time cost and stays a separate step.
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
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.30.5"
        }
    }
    packaging {
        jniLibs {
            // Keep the compressed, installer-extracted layout: adrenotools loads
            // its hook libraries from the extracted native library directory.
            // Every core library must therefore be named lib*.so — some vendor
            // installers (Unisoc Anbernic firmware) only unpack libraries with
            // that prefix and silently skip the rest, which left Flycast
            // unloadable and made every Dreamcast launch fail.
            useLegacyPackaging = true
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

dependencies {
    // Bounded, content-based BIOS detection also accepts renamed 7z archives.
    implementation(libs.commons.compress)
    implementation(libs.xz)
    implementation(project(":core:android:dreamcast"))
    implementation(project(":core:android:megadrive"))
    implementation(project(":core:android:model3"))
    implementation(project(":core:android:saturn"))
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
    // Compose constraints are required separately in app and instrumentation configurations.
    @Suppress("AvoidDuplicateDependencies")
    implementation(platform(libs.androidx.compose.bom))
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
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.analytics)
    implementation(libs.firebase.firestore)
    implementation(libs.firebase.auth)
    ksp(libs.androidx.room.compiler)
    discordSdkDirectory?.let { sdkDir ->
        implementation(files(sdkDir.resolve("discord_partner_sdk.aar")))
    }
    testImplementation(libs.junit)
    testImplementation(libs.json)
    testImplementation("org.robolectric:robolectric:4.17")
    @Suppress("AvoidDuplicateDependencies")
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

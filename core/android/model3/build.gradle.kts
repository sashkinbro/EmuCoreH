// SPDX-FileCopyrightText: 2026 SBRO
// SPDX-License-Identifier: GPL-3.0-only
plugins { alias(libs.plugins.android.library) }

android {
    namespace = "com.sbro.emucoreh.core.ech_m3"
    compileSdk { version = release(37) }
    ndkVersion = "29.0.14206865"
    defaultConfig {
        minSdk = 26
        ndk { abiFilters += "arm64-v8a" }
        externalNativeBuild {
            cmake { arguments += listOf("-DANDROID_STL=c++_static", "-DEMUCORE_PGO_MODE=${providers.gradleProperty("emucore.pgo").getOrElse("use")}", "-DEMUCORE_LTO=${providers.gradleProperty("emucore.lto").getOrElse("thin")}") }
        }
    }
    buildTypes {
        // The app always runs Model 3 on OpenGL; the unfinished Vulkan renderer is for tests only.
        debug {
            externalNativeBuild { cmake { arguments += "-DMODEL3_ENABLE_EXPERIMENTAL_VULKAN=ON" } }
        }
        release {
            externalNativeBuild {
                cmake {
                    arguments += listOf(
                        "-DCMAKE_C_FLAGS_RELWITHDEBINFO=-O3 -g -DNDEBUG",
                        "-DCMAKE_CXX_FLAGS_RELWITHDEBINFO=-O3 -g -DNDEBUG"
                    )
                }
            }
        }
    }
    externalNativeBuild {
        cmake {
            path = file("../../model3/CMakeLists.txt")
            version = "3.30.5"
        }
    }
}

val prepareEchM3Assets = tasks.register<Sync>("prepareEchM3Assets") {
    description = "Package pinned Model 3 ROM definitions and emulator source notices"
    from("../../model3/Config/Games.xml") { into("ech_m3") }
    from("../../model3") {
        include("LICENSE", "THIRD-PARTY-NOTICES.txt", "UPSTREAM.txt", "README-ANDROID.md", "licenses/**")
        into("licenses/ech_m3")
    }
    into(layout.buildDirectory.dir("generated/echM3Assets"))
}
tasks.named("preBuild") { dependsOn(prepareEchM3Assets) }

androidComponents.onVariants { variant ->
    variant.sources.assets?.addStaticSourceDirectory(layout.buildDirectory.dir("generated/echM3Assets").get().asFile.absolutePath)
}

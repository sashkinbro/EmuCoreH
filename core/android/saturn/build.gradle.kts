// SPDX-License-Identifier: GPL-3.0-only
plugins { alias(libs.plugins.android.library) }
android {
    namespace = "com.sbro.emucoreh.core.saturn"
    compileSdk { version = release(37) }
    ndkVersion = "29.0.14206865"
    defaultConfig {
        minSdk = 26
        ndk { abiFilters += "arm64-v8a" }
        externalNativeBuild { cmake { arguments += listOf("-DANDROID_STL=c++_static", "-DEMUCORE_PGO_MODE=${providers.gradleProperty("emucore.pgo").getOrElse("use")}", "-DEMUCORE_LTO=${providers.gradleProperty("emucore.lto").getOrElse("thin")}") } }
    }
    buildTypes {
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
    externalNativeBuild { cmake { path = file("../../saturn/CMakeLists.txt"); version = "3.30.5" } }
}
val prepareSaturnAssets = tasks.register<Sync>("prepareSaturnAssets") {
    from("../../saturn") { include("LICENSE", "THIRD-PARTY-NOTICES.txt", "UPSTREAM.txt", "licenses/**"); into("licenses/saturn") }
    into(layout.buildDirectory.dir("generated/saturnAssets"))
}
tasks.named("preBuild") { dependsOn(prepareSaturnAssets) }
androidComponents.onVariants { variant ->
    variant.sources.assets?.addStaticSourceDirectory(layout.buildDirectory.dir("generated/saturnAssets").get().asFile.absolutePath)
}

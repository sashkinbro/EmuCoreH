// Android wrapper around the vendored ECH-DC core in core/dreamcast.
//
// This module does not contain any Java/Kotlin code or ECH-DC's own
// frontend: it only compiles the upstream CMake project with LIBRETRO=ON,
// producing libemucore_dreamcast.so. The EmuCoreH JNI bridge in :app loads the
// produced library at runtime through dlopen.
plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.sbro.emucoreh.core.ech_dc"
    compileSdk {
        version = release(37)
    }
    ndkVersion = "29.0.14206865"

    defaultConfig {
        minSdk = 26
        ndk {
            abiFilters += "arm64-v8a"
        }
        externalNativeBuild {
            cmake {
                arguments += listOf(
                    "-DLIBRETRO=ON",
                    // Every shipped core is named libemucore_*.so: the Android
                    // installer only unpacks libraries with the lib prefix, and
                    // the app loads the cores by these names.
                    "-DEMUCORE_LIBRETRO_OUTPUT_NAME=libemucore_dreamcast",
                    "-DANDROID_STL=c++_shared",
                    "-DUSE_HOST_SDL=OFF",
                    "-DUSE_HOST_LIBZIP=OFF",
                    "-DUSE_HOST_GLSLANG=OFF",
                    "-DEMUCORE_PGO_MODE=${providers.gradleProperty("emucore.pgo").getOrElse("use")}",
                    "-DEMUCORE_LTO=${providers.gradleProperty("emucore.lto").getOrElse("thin")}"
                )
                targets += "ech_dc_libretro"
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("../../dreamcast/CMakeLists.txt")
            version = "3.30.5"
        }
    }

    buildTypes {
        debug {
            // This module compiles the emulator itself. Keep the debug symbols,
            // but optimize the core so test APKs measure real emulation speed.
            externalNativeBuild {
                cmake {
                    arguments += listOf(
                        "-DCMAKE_C_FLAGS_DEBUG=-O3 -g -DNDEBUG",
                        "-DCMAKE_CXX_FLAGS_DEBUG=-O3 -g -DNDEBUG"
                    )
                }
            }
        }
        release {
            externalNativeBuild {
                cmake {
                    arguments += listOf(
                        "-DENABLE_LOG=OFF",
                        "-DUSE_BREAKPAD=OFF",
                        "-DENABLE_GDB_SERVER=OFF",
                        "-DENABLE_DC_PROFILER=OFF",
                        "-DENABLE_FC_PROFILER=OFF",
                        "-DTEST_AUTOMATION=OFF",
                        "-DCMAKE_C_FLAGS_RELWITHDEBINFO=-O3 -g -DNDEBUG",
                        "-DCMAKE_CXX_FLAGS_RELWITHDEBINFO=-O3 -g -DNDEBUG"
                    )
                }
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

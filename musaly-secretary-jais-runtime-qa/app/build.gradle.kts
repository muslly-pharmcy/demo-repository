plugins { id("com.android.application") }
val sourcePath = providers.gradleProperty("llamaSource").orNull
    ?: error("Supply -PllamaSource=/absolute/path/to/clean/pinned/llama.cpp")
android {
    namespace = "com.musaly.jais.runtimeqa"
    compileSdk = 35
    ndkVersion = "29.0.14206865"
    defaultConfig {
        applicationId = "com.musaly.jais.runtimeqa"
        minSdk = 33
        targetSdk = 35
        versionCode = 1
        versionName = "0.0.1-runtime-test-only"
        testInstrumentationRunner = "com.musaly.jais.runtimeqa.JaisSmokeInstrumentation"
        ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
        externalNativeBuild {
            cmake { arguments += listOf("-DLLAMA_SOURCE=$sourcePath", "-DANDROID_STL=c++_shared") }
        }
    }
    externalNativeBuild {
        cmake { path = file("src/main/cpp/CMakeLists.txt"); version = "3.31.5" }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}


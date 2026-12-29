plugins { id("com.android.application") }
val sourcePath = providers.gradleProperty("llamaSource").orNull
    ?: error("Supply -PllamaSource=/absolute/path/to/clean/pinned/llama.cpp")
android {
    namespace = "com.musaly.nativechat.probe"
    compileSdk = 35
    ndkVersion = "29.0.14206865"
    defaultConfig {
        applicationId = "com.musaly.nativechat.probe"
        minSdk = 33
        targetSdk = 35
        versionCode = 1
        versionName = "0.0.1-build-probe"
        ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
        externalNativeBuild {
            cmake { arguments += listOf("-DLLAMA_SOURCE=$sourcePath", "-DANDROID_STL=c++_shared") }
        }
    }
    externalNativeBuild {
        cmake { path = file("src/main/cpp/CMakeLists.txt"); version = "3.31.5" }
    }
    sourceSets.getByName("main").java.srcDir("generated-session")
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies { testImplementation("junit:junit:4.13.2") }

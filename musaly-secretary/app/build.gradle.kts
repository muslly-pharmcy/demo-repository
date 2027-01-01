plugins { id("com.android.application") }
val sourcePath = providers.gradleProperty("llamaSource").get()
val bridge = file("../../musaly-secretary-native-generation-probe/app/src/main")
val shared = tasks.register<Sync>("syncModelFiles") {
    from(bridge.resolve("java")) {
        include("com/musaly/nativechat/ModelImportCore.java",
                "com/musaly/nativechat/VerifiedModelFile.java",
                "com/musaly/nativechat/LocalNative.java")
    }
    into(layout.buildDirectory.dir("generated/model-files"))
}
tasks.named("preBuild").configure { dependsOn(shared) }
android {
    namespace = "com.musaly.secretary"
    compileSdk = 35
    ndkVersion = "29.0.14206865"
    defaultConfig {
        applicationId = "com.musaly.secretary.pilot"
        minSdk = 33
        targetSdk = 35
        versionCode = 10
        versionName = "0.7.3-separate-pilot"
        ndk { abiFilters += listOf("arm64-v8a","x86_64") }
        externalNativeBuild {
            cmake { arguments += listOf("-DLLAMA_SOURCE=$sourcePath","-DANDROID_STL=c++_shared","-DMUSALY_SMALL=ON") }
        }
    }
    externalNativeBuild {
        cmake { path = bridge.resolve("cpp/CMakeLists.txt"); version = "3.31.5" }
    }
    sourceSets.getByName("main").java.srcDir(layout.buildDirectory.dir("generated/model-files"))
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
dependencies { testImplementation("junit:junit:4.13.2") }

plugins { id("com.android.application") }
android {
 namespace = "com.musaly.secretary"
 compileSdk = 35
 defaultConfig { applicationId = "com.musaly.secretary.voice"; minSdk = 26; targetSdk = 35; versionCode = 4; versionName = "0.4.0" }
 compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}

dependencies { testImplementation("junit:junit:4.13.2") }

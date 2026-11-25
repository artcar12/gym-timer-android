plugins { id("com.android.application") version "9.5.2" }

android {
    namespace = "s1.alarm"
    compileSdk = 37
    defaultConfig {
        applicationId = "s1.alarm"
        minSdk = 29
        targetSdk = 36
        versionCode = 1
        versionName = "s1"
    }
    sourceSets["main"].manifest.srcFile("src/main/AndroidManifest.xml")
}
dependencies { implementation("androidx.core:core-ktx:1.19.1") }

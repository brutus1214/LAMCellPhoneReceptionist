plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "com.lamart.receptionist"
    compileSdk = 35
    defaultConfig { applicationId = "com.lamart.receptionist"; minSdk = 26; targetSdk = 35; versionCode = 4; versionName = "0.2.2" }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    testOptions { unitTests.isIncludeAndroidResources = true }
    signingConfigs {
        create("lamRelease") {
            val path = System.getenv("LAM_KEYSTORE")
            if (!path.isNullOrBlank()) {
                storeFile = file(path)
                storePassword = System.getenv("LAM_STORE_PASSWORD")
                keyAlias = System.getenv("LAM_KEY_ALIAS")
                keyPassword = System.getenv("LAM_KEY_PASSWORD")
            }
        }
    }
    buildTypes { getByName("release") { if (!System.getenv("LAM_KEYSTORE").isNullOrBlank()) signingConfig = signingConfigs.getByName("lamRelease") } }
}
dependencies {
    implementation("androidx.core:core:1.12.0")
    implementation("androidx.work:work-runtime-ktx:2.10.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
}

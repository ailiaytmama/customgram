import java.util.Properties
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("io.github.takahirom.roborazzi")
}
val api = Properties().apply { rootProject.file("secrets.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) } }
val ks = Properties().apply { rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) } }
android {
    namespace = "app.customgram"
    compileSdk = 36
    defaultConfig {
        applicationId = "app.customgram"
        minSdk = 29
        targetSdk = 36
        versionCode = 2
        versionName = "0.2"
        ndk { abiFilters += "arm64-v8a" }
        // Telegram API keys come from secrets.properties, which is never committed.
        buildConfigField("int", "API_ID", api.getProperty("api_id", "0")); buildConfigField("String", "API_HASH", "\"${api.getProperty("api_hash", "")}\"")
    }
    signingConfigs { if (ks.isNotEmpty()) create("rel") {
        storeFile = rootProject.file(ks.getProperty("file")); storePassword = ks.getProperty("pass"); keyAlias = "customgram"; keyPassword = ks.getProperty("pass")
    } }
    buildTypes { release { isMinifyEnabled = true; isShrinkResources = true; proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro"); if (ks.isNotEmpty()) signingConfig = signingConfigs.getByName("rel") } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true; buildConfig = true }
    // Compressed native code makes the download several times smaller.
    packaging { jniLibs.useLegacyPackaging = true }
    testOptions { unitTests { isIncludeAndroidResources = true; all { it.maxHeapSize = "2g"; it.systemProperty("robolectric.graphicsMode", "NATIVE") } } }
    lint { checkReleaseBuilds = false }
}
dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.10.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.lifecycle:lifecycle-process:2.9.4")
    implementation("androidx.exifinterface:exifinterface:1.4.1")
    implementation("io.coil-kt.coil3:coil-compose:3.3.0")
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")
    implementation("androidx.media3:media3-exoplayer:1.8.0")
    implementation("androidx.camera:camera-camera2:1.5.1")
    implementation("androidx.camera:camera-lifecycle:1.5.1")
    implementation("androidx.camera:camera-video:1.5.1")
    implementation("androidx.camera:camera-view:1.5.1")
    implementation("com.airbnb.android:lottie-compose:6.7.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.16")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.50.0")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.50.0")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
tasks.withType<Test>().configureEach { systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2/"); systemProperty("robolectric.dependency.repo.id", "gcs") }
System.getenv("TDJNI")?.let { lib -> tasks.withType<Test>().configureEach { systemProperty("java.library.path", File(lib).parent); environment("TDJNI", lib) } }

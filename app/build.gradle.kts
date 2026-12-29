plugins { id("com.android.application"); id("org.jetbrains.kotlin.android"); id("org.jetbrains.kotlin.plugin.compose") }
val nativeEnabled = providers.gradleProperty("enableNative").orNull != "false"
val vulkanEnabled = providers.gradleProperty("enableVulkan").orNull == "true"
require(!vulkanEnabled || nativeEnabled) { "Vulkan requires native inference" }
android {
 namespace = "com.localai.workspace"
 compileSdk = 35
 defaultConfig { applicationId = "com.localai.workspace"; minSdk = if (vulkanEnabled) 28 else 26; targetSdk = 35; versionCode = 25; versionName = if (vulkanEnabled) "0.5.18-vulkan-preview" else "0.5.18-preview" }
 compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
 buildFeatures { compose = true; buildConfig = true }
 defaultConfig { testInstrumentationRunner = "com.localai.workspace.LocalSmokeRunner" }
 defaultConfig {
  buildConfigField("boolean", "NATIVE_ENABLED", nativeEnabled.toString())
  buildConfigField("boolean", "VULKAN_ENABLED", vulkanEnabled.toString())
 }
 if (nativeEnabled) {
  ndkVersion = "27.2.12479018"
  defaultConfig {
   ndk { abiFilters.add("arm64-v8a") }
   externalNativeBuild { cmake { arguments.addAll(listOf("-DANDROID_STL=c++_shared", "-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON", "-DLOCALAI_ENABLE_VULKAN=${if (vulkanEnabled) "ON" else "OFF"}")) } }
  }
  externalNativeBuild { cmake { path = file("src/main/cpp/CMakeLists.txt"); version = "3.22.1" } }
 }
}
dependencies {
 testImplementation("junit:junit:4.13.2")
 testImplementation("org.json:json:20240303")
 implementation(platform("androidx.compose:compose-bom:2024.12.01"))
 implementation("androidx.activity:activity-compose:1.10.0")
 implementation("androidx.compose.material3:material3")
 implementation("androidx.compose.foundation:foundation")
 // Bundled Latin-script OCR: no first-use model download required.
 implementation("com.google.mlkit:text-recognition:16.0.1")
}

kotlin { jvmToolchain(17) }

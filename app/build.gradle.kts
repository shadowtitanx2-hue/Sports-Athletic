import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy
import java.net.URI
import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
}

abstract class GenerateDebugNetworkSecurityConfigTask : DefaultTask() {
  @get:Input
  abstract val cleartextHosts: org.gradle.api.provider.ListProperty<String>

  @get:OutputDirectory
  abstract val outputDir: DirectoryProperty

  @TaskAction
  fun generate() {
    val hosts = cleartextHosts.get()
      .map { it.trim() }
      .filter { it.isNotEmpty() }
      .distinct()
    val xmlDir = outputDir.get().asFile.resolve("xml")
    xmlDir.mkdirs()
    val xmlFile = xmlDir.resolve("network_security_config.xml")
    val domainEntries = hosts.joinToString("\n        ") { host ->
      """<domain includeSubdomains="false">$host</domain>"""
    }
    xmlFile.writeText(
      """
      <?xml version="1.0" encoding="utf-8"?>
      <network-security-config>
          <base-config cleartextTrafficPermitted="false">
              <trust-anchors>
                  <certificates src="system" />
              </trust-anchors>
          </base-config>
          <!-- Debug-only exception generated from DEBUG_BACKEND_HOST / DEBUG_BACKEND_BASE_URL plus loopback/emulator host. -->
          <domain-config cleartextTrafficPermitted="true">
              $domainEntries
          </domain-config>
      </network-security-config>
      """.trimIndent() + "\n"
    )
  }
}

val defaultCloudBackendBaseUrl = "https://sports-athletic-api.onrender.com/api/v1/"

val explicitDebugBackendHost: String? = (
  (project.findProperty("DEBUG_BACKEND_HOST") as String?)
    ?: System.getenv("DEBUG_BACKEND_HOST")
  )?.trim()?.takeIf { it.isNotEmpty() }?.also { host ->
    require(Regex("^[A-Za-z0-9.-]+$").matches(host)) {
      "DEBUG_BACKEND_HOST inválido: '$host'. Usa solo IP o nombre de host sin esquema ni puerto."
    }
  }

val explicitDebugBackendPort: Int? = (
  (project.findProperty("DEBUG_BACKEND_PORT") as String?)
    ?: System.getenv("DEBUG_BACKEND_PORT")
  )?.trim()?.takeIf { it.isNotEmpty() }?.let { raw ->
    raw.toIntOrNull()?.takeIf { it in 1..65535 }
      ?: throw IllegalArgumentException("DEBUG_BACKEND_PORT inválido: '$raw'. Debe estar entre 1 y 65535.")
  }

val debugBackendBaseUrl: String = (
  (project.findProperty("DEBUG_BACKEND_BASE_URL") as String?)
    ?: System.getenv("DEBUG_BACKEND_BASE_URL")
    ?: ""
  ).trim().let { overrideUrl ->
    if (overrideUrl.isNotEmpty()) {
      require(overrideUrl.startsWith("https://") || overrideUrl.startsWith("http://")) {
        "DEBUG_BACKEND_BASE_URL inválido: '$overrideUrl'. Debe iniciar con https:// o http://."
      }
      val normalized = if (overrideUrl.endsWith("/")) overrideUrl else "$overrideUrl/"
      val parsedHost = URI(normalized).host?.trim().orEmpty()
      require(parsedHost.isNotEmpty()) {
        "DEBUG_BACKEND_BASE_URL no contiene un host válido: '$normalized'"
      }
      normalized
    } else if (explicitDebugBackendHost != null || explicitDebugBackendPort != null) {
      val host = explicitDebugBackendHost ?: "10.0.2.2"
      val port = explicitDebugBackendPort ?: 8080
      "http://$host:$port/api/v1/"
    } else {
      defaultCloudBackendBaseUrl
    }
  }

val debugCleartextHosts: List<String> = linkedSetOf<String>().apply {
  if (!explicitDebugBackendHost.isNullOrBlank()) {
    add(explicitDebugBackendHost)
  }
  val overrideHttpHost = runCatching {
    val parsed = URI(debugBackendBaseUrl)
    if (parsed.scheme.equals("http", ignoreCase = true)) parsed.host?.trim() else null
  }.getOrNull()
  if (!overrideHttpHost.isNullOrBlank()) {
    add(overrideHttpHost)
  }
  add("10.0.2.2")
  add("127.0.0.1")
  add("localhost")
}.toList()

val releaseBackendBaseUrl: String = (
  (project.findProperty("BACKEND_API_BASE_URL_RELEASE") as String?)
    ?: System.getenv("BACKEND_API_BASE_URL_RELEASE")
    ?: defaultCloudBackendBaseUrl
  ).trim().ifEmpty { defaultCloudBackendBaseUrl }.let { raw ->
    val normalized = if (raw.endsWith("/")) raw else "$raw/"
    require(normalized.startsWith("https://", ignoreCase = true)) {
      "BACKEND_API_BASE_URL_RELEASE debe usar HTTPS estrictamente: '$normalized'"
    }
    val hostPart = URI(normalized).host?.lowercase().orEmpty()
    require(hostPart.isNotEmpty()) {
      "BACKEND_API_BASE_URL_RELEASE no contiene un host válido: '$normalized'"
    }
    val isPrivateOrLocal = hostPart == "localhost" ||
      hostPart == "127.0.0.1" ||
      hostPart == "::1" ||
      hostPart.startsWith("10.") ||
      hostPart.startsWith("192.168.") ||
      Regex("^172\\.(1[6-9]|2[0-9]|3[0-1])\\.").containsMatchIn(hostPart)
    require(!isPrivateOrLocal) {
      "BACKEND_API_BASE_URL_RELEASE no puede apuntar a localhost ni a una IP privada LAN: '$hostPart'"
    }
    normalized
  }

android {
  namespace = "com.example"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.aistudio.sportsathletic.lmbqye"
    minSdk = 24
    targetSdk = 36
    versionCode = 1
    versionName = "1.0"
    buildConfigField("boolean", "PARENT_PORTAL_ENABLED", "false")
    buildConfigField("boolean", "IZIPAY_LIVE_ENABLED", "false")
    buildConfigField("boolean", "AI_VIDEO_ANALYSIS_ENABLED", "false")
    buildConfigField("boolean", "ANDROID_RECORDING_WIDGET_ENABLED", "true")
    buildConfigField("boolean", "ADVANCED_RANKINGS_ENABLED", "false")
    buildConfigField("String", "BACKEND_API_BASE_URL", "\"$releaseBackendBaseUrl\"")

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  // Do not remove or modify these signingConfigs. They are necessary for building, installing,
  // and updating Android apps in AI Studio.
  signingConfigs {
    create("release") {
      val keystorePath = System.getenv("KEYSTORE_PATH") ?: "${rootDir}/my-upload-key.jks"
      storeFile = file(keystorePath)
      storePassword = System.getenv("STORE_PASSWORD")
      keyAlias = "upload"
      keyPassword = System.getenv("KEY_PASSWORD")
    }
    create("debugConfig") {
      storeFile = file("${rootDir}/debug.keystore")
      storePassword = "android"
      keyAlias = "androiddebugkey"
      keyPassword = "android"
    }
  }

  buildTypes {
    release {
      isCrunchPngs = false
      isMinifyEnabled = false
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      buildConfigField("String", "BACKEND_API_BASE_URL", "\"$releaseBackendBaseUrl\"")
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
      buildConfigField("String", "BACKEND_API_BASE_URL", "\"$debugBackendBaseUrl\"")
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("debugConfig")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  buildFeatures {
    compose = true
    buildConfig = true
  }
  testOptions { unitTests { isIncludeAndroidResources = true } }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
}

val generateDebugNetSecTask = tasks.register<GenerateDebugNetworkSecurityConfigTask>(
  "generateDebugNetworkSecurityConfig"
) {
  cleartextHosts.set(project.provider { debugCleartextHostsValue() })
}

fun debugCleartextHostsValue(): List<String> = debugCleartextHosts

androidComponents {
  onVariants(selector().withBuildType("debug")) { variant ->
    variant.sources.res?.addGeneratedSourceDirectory(
      generateDebugNetSecTask,
      GenerateDebugNetworkSecurityConfigTask::outputDir
    )
  }
}

// Configure the Secrets Gradle Plugin to use .env and .env.example files
// to match the convention used in Web projects.
secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
  ignoreList.add("FIREBASE_APPCHECK_DEBUG_TOKEN")
}

googleServices { missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN }

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation(platform(libs.androidx.compose.bom))
  implementation(platform(libs.firebase.bom))
  // implementation(libs.accompanist.permissions)
  implementation(libs.androidx.activity.compose)
  // implementation(libs.androidx.camera.camera2)
  // implementation(libs.androidx.camera.core)
  // implementation(libs.androidx.camera.lifecycle)
  // implementation(libs.androidx.camera.view)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.navigation.compose)
  // implementation(libs.androidx.room.ktx)
  // implementation(libs.androidx.room.runtime)
  implementation(libs.coil.compose)
  implementation(libs.converter.moshi)
  implementation(libs.firebase.ai)
  implementation(libs.firebase.firestore)
  implementation(libs.firebase.auth)
  implementation(libs.firebase.config)
  implementation(libs.firebase.functions)
  implementation(libs.firebase.messaging)
  implementation(libs.androidx.credentials)
  implementation(libs.androidx.credentials.play.services)
  implementation(libs.googleid)
  implementation(libs.firebase.appcheck.recaptcha)
  debugImplementation(libs.firebase.appcheck.debug)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.logging.interceptor)
  implementation(libs.moshi.kotlin)
  implementation(libs.okhttp)
  // implementation(libs.play.services.location)
  implementation(libs.retrofit)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.okhttp.mockwebserver)
  testImplementation(libs.robolectric)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
  // "ksp"(libs.androidx.room.compiler)
  // "ksp"(libs.moshi.kotlin.codegen)
}

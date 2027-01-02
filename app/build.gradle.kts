import java.io.StringReader
import java.util.Properties

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.compose.compiler)
  alias(libs.plugins.ksp)
}

android {
  namespace = "com.dayone.app"
  compileSdk {
    version = release(37) {
      minorApiLevel = 1
    }
  }
  defaultConfig {
    applicationId = "gr.meraproti.app"
    minSdk = 26
    targetSdk = 36
    versionCode = 41
    versionName = "1.2.13"
    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  val keystorePropertiesText = providers.fileContents(
    rootProject.layout.projectDirectory.file("keystore.properties"),
  ).asText.orNull
  val keystoreProperties = Properties().apply {
    if (!keystorePropertiesText.isNullOrBlank()) {
      StringReader(keystorePropertiesText).use(::load)
    }
  }

  fun resolveSigningValue(key: String, fallbackPropertyKey: String? = null): String? =
    providers.gradleProperty(key)
      .orElse(providers.environmentVariable(key))
      .orNull
      ?.trim()
      ?.takeIf { it.isNotEmpty() }
      ?: keystoreProperties.getProperty(key)?.trim()?.takeIf { it.isNotEmpty() }
      ?: fallbackPropertyKey?.let {
        keystoreProperties.getProperty(it)?.trim()?.takeIf { value -> value.isNotEmpty() }
      }

  val releaseKeystorePath = resolveSigningValue("MERAPROTI_KEYSTORE_PATH", "storeFile")
  val releaseKeystorePassword = resolveSigningValue("MERAPROTI_KEYSTORE_PASSWORD", "storePassword")
  val releaseKeyAlias = resolveSigningValue("MERAPROTI_KEY_ALIAS", "keyAlias")
  val releaseKeyPassword = resolveSigningValue("MERAPROTI_KEY_PASSWORD", "keyPassword")
  val releaseKeystoreFile = releaseKeystorePath?.let { file(it) }
  val hasReleaseSigning = releaseKeystoreFile != null &&
    releaseKeystoreFile.exists() &&
    releaseKeystoreFile.isFile &&
    releaseKeystorePassword != null &&
    releaseKeyAlias != null &&
    releaseKeyPassword != null

  signingConfigs {
    if (hasReleaseSigning) {
      create("release") {
        storeFile = releaseKeystoreFile
        storePassword = releaseKeystorePassword
        keyAlias = releaseKeyAlias
        keyPassword = releaseKeyPassword
      }
    }
  }

  buildTypes {
    release {
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      if (hasReleaseSigning) {
        signingConfig = signingConfigs.getByName("release")
      }
    }
  }

  sourceSets {
    getByName("androidTest") {
      assets.directories.add("$projectDir/schemas")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }
  buildFeatures {
    compose = true
    aidl = false
    buildConfig = false
    shaders = false
  }

  packaging {
    resources {
      excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
  }

  lint {
    abortOnError = true
    checkReleaseBuilds = true
  }
}

ksp {
  arg("room.schemaLocation", "$projectDir/schemas")
}

kotlin {
  jvmToolchain(17)
}

dependencies {
  val composeBom = platform(libs.androidx.compose.bom)
  val coroutinesBom = platform(libs.kotlinx.coroutines.bom)
  val serializationBom = platform(libs.kotlinx.serialization.bom)
  implementation(composeBom)
  implementation(coroutinesBom)
  implementation(serializationBom)
  testImplementation(coroutinesBom)
  testImplementation(serializationBom)
  androidTestImplementation(composeBom)
  androidTestImplementation(coroutinesBom)
  androidTestImplementation(serializationBom)

  // Core Android dependencies
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.documentfile)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.work.runtime.ktx)

  // Arch Components
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.viewmodel.compose)

  // Room
  implementation(libs.androidx.room.runtime)
  implementation(libs.androidx.room.ktx)
  ksp(libs.androidx.room.compiler)

  // Compose
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.material.icons.extended)
  // Tooling
  debugImplementation(libs.androidx.compose.ui.tooling)
  // Instrumented tests
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  debugImplementation(libs.androidx.compose.ui.test.manifest)

  // Local tests: jUnit, coroutines, Android runner
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)

  // Instrumented tests: jUnit rules and runners
  androidTestImplementation(libs.androidx.room.testing)
  androidTestImplementation(libs.androidx.test.core)
  androidTestImplementation(libs.androidx.test.ext.junit)
  androidTestImplementation(libs.androidx.test.runner)
  androidTestImplementation(libs.androidx.test.espresso.core)
  androidTestImplementation(libs.kotlinx.coroutines.test)
}

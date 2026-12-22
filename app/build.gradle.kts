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
    versionCode = 10
    versionName = "1.0.9"
    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  fun resolveSigningValue(key: String): String? =
    providers.gradleProperty(key)
      .orElse(providers.environmentVariable(key))
      .orNull
      ?.trim()
      ?.takeIf { it.isNotEmpty() }

  val releaseKeystorePath = resolveSigningValue("MERAPROTI_KEYSTORE_PATH")
  val releaseKeystorePassword = resolveSigningValue("MERAPROTI_KEYSTORE_PASSWORD")
  val releaseKeyAlias = resolveSigningValue("MERAPROTI_KEY_ALIAS")
  val releaseKeyPassword = resolveSigningValue("MERAPROTI_KEY_PASSWORD")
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
  val serializationBom = platform(libs.kotlinx.serialization.bom)
  implementation(composeBom)
  implementation(serializationBom)
  testImplementation(serializationBom)
  androidTestImplementation(composeBom)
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

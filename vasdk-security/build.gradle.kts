plugins {
  alias(libs.plugins.android.library)
  `maven-publish`
}

group = rootProject.extra["vasdkGroup"] as String
version = rootProject.extra["vasdkVersion"] as String

android {
  namespace = "com.valdevra.vas.security"
  compileSdk = rootProject.extra["vasdkCompileSdk"] as Int

  defaultConfig {
    minSdk = rootProject.extra["vasdkMinSdk"] as Int
    consumerProguardFiles("consumer-rules.pro")
  }

  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }

  testOptions {
    unitTests { isIncludeAndroidResources = true }
  }

  publishing {
    singleVariant("release") {
      withSourcesJar()
    }
  }
}

dependencies {
  api(project(":vasdk-core"))
  testImplementation(libs.junit)
  testImplementation(libs.robolectric)
  testImplementation(libs.androidx.core)
}

afterEvaluate {
  publishing {
    publications {
      create<MavenPublication>("release") {
        from(components["release"])
        artifactId = "vasdk-security"
        pom {
          name.set("VASDK Security")
          description.set("Valdevra Android Studio SDK — Android Keystore AES-GCM encryption, hashing, and validation.")
        }
      }
    }
  }
}

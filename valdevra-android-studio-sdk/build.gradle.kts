plugins {
  alias(libs.plugins.android.library)
  `maven-publish`
}

group = rootProject.extra["vasdkGroup"] as String
version = rootProject.extra["vasdkVersion"] as String

android {
  namespace = "com.valdevra.vas"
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
  api(project(":vasdk-concurrency"))
  api(project(":vasdk-runtime"))
  api(project(":vasdk-architecture"))
  api(project(":vasdk-ui"))
  api(project(":vasdk-data"))
  api(project(":vasdk-network"))
  api(project(":vasdk-security"))
  api(project(":vasdk-platform"))
  api(project(":vasdk-media"))
  api(project(":vasdk-hardware"))
  api(project(":vasdk-services"))
  testImplementation(libs.junit)
  testImplementation(libs.robolectric)
  testImplementation(libs.androidx.core)
}

afterEvaluate {
  publishing {
    publications {
      create<MavenPublication>("release") {
        from(components["release"])
        artifactId = "valdevra-android-studio-sdk"
        pom {
          name.set("VAS — Valdevra Android Studio SDK")
          description.set("An independent, lightweight, high-performance native Android SDK and development ecosystem for building modern Android applications.")
        }
      }
    }
  }
}

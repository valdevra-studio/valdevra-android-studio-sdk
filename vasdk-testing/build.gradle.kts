plugins {
  alias(libs.plugins.android.library)
  `maven-publish`
}

group = rootProject.extra["vasdkGroup"] as String
version = rootProject.extra["vasdkVersion"] as String

android {
  namespace = "com.valdevra.vas.testing"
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
  api(project(":vasdk-ui"))
  testImplementation(libs.junit)
  testImplementation(libs.robolectric)
  testImplementation(libs.androidx.core)
}

afterEvaluate {
  publishing {
    publications {
      create<MavenPublication>("release") {
        from(components["release"])
        artifactId = "vasdk-testing"
        pom {
          name.set("VASDK Testing")
          description.set("Valdevra Android Studio SDK — Deterministic test dispatchers, virtual clock, UI driver, leak tracker, and microbenchmark suite.")
        }
      }
    }
  }
}

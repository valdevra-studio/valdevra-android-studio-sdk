plugins {
  alias(libs.plugins.android.library)
  `maven-publish`
}

group = rootProject.extra["vasdkGroup"] as String
version = rootProject.extra["vasdkVersion"] as String

android {
  namespace = "com.valdevra.vas.media"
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
  api(project(":vasdk-data"))
  api(project(":vasdk-network"))
  testImplementation(libs.junit)
  testImplementation(libs.robolectric)
  testImplementation(libs.androidx.core)
}

afterEvaluate {
  publishing {
    publications {
      create<MavenPublication>("release") {
        from(components["release"])
        artifactId = "vasdk-media"
        pom {
          name.set("VASDK Media")
          description.set("Valdevra Android Studio SDK — Native Camera2, Bitmap decoding, image caching, audio, and PDF rendering.")
        }
      }
    }
  }
}

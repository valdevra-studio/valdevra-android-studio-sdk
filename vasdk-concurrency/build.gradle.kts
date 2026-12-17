plugins {
  alias(libs.plugins.kotlin.jvm)
  `maven-publish`
}

group = rootProject.extra["vasdkGroup"] as String
version = rootProject.extra["vasdkVersion"] as String

java {
  sourceCompatibility = JavaVersion.VERSION_11
  targetCompatibility = JavaVersion.VERSION_11
  withSourcesJar()
}

kotlin {
  compilerOptions {
    jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11)
  }
}

dependencies {
  api(project(":vasdk-core"))
  testImplementation(libs.junit)
}

publishing {
  publications {
    create<MavenPublication>("maven") {
      from(components["java"])
      artifactId = "vasdk-concurrency"
      pom {
        name.set("VASDK Concurrency")
        description.set("Valdevra Android Studio SDK — Lightweight structured concurrency and reactive state primitives.")
      }
    }
  }
}

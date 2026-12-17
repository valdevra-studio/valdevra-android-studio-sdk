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
  api(project(":vasdk-concurrency"))
  testImplementation(libs.junit)
}

publishing {
  publications {
    create<MavenPublication>("maven") {
      from(components["java"])
      artifactId = "vasdk-ai"
      pom {
        name.set("VASDK AI")
        description.set("Valdevra Android Studio SDK — Optional, provider-agnostic AI model, streaming, structured output, and agent/tool contracts.")
      }
    }
  }
}

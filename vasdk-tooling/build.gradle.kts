plugins {
  alias(libs.plugins.kotlin.jvm)
  `java-gradle-plugin`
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
  compileOnly(gradleApi())
  testImplementation(libs.junit)
  testImplementation(gradleTestKit())
}

gradlePlugin {
  plugins {
    create("vasdkDoctor") {
      id = "com.valdevra.vas.doctor"
      implementationClass = "com.valdevra.vas.tooling.VasdkDoctorPlugin"
      displayName = "VASDK Architecture & Footprint Doctor"
      description = "Validates VASDK module independence, acyclic dependency graph, and artifact size budgets."
    }
  }
}

publishing {
  publications {
    withType<MavenPublication>().configureEach {
      pom {
        name.set("VASDK Tooling")
        description.set("Valdevra Android Studio SDK — Architecture validator, footprint auditor, module scaffolder, and Gradle Doctor plugin.")
      }
    }
  }
}

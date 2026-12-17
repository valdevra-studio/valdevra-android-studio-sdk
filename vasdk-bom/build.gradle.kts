plugins {
  `java-platform`
  `maven-publish`
}

group = rootProject.extra["vasdkGroup"] as String
version = rootProject.extra["vasdkVersion"] as String

dependencies {
  constraints {
    api(project(":valdevra-android-studio-sdk"))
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
    api(project(":vasdk-ai"))
    api(project(":vasdk-testing"))
    api(project(":vasdk-tooling"))
    api(project(":vasdk-compat"))
  }
}

publishing {
  publications {
    create<MavenPublication>("maven") {
      from(components["javaPlatform"])
      artifactId = "valdevra-android-studio-sdk-bom"
      pom {
        name.set("VAS BOM — Valdevra Android Studio SDK")
        description.set("Valdevra Android Studio SDK (VAS) — Bill of Materials aligning all SDK and tooling artifact versions.")
      }
    }
  }
}

pluginManagement {
  repositories {
    google {
      content {
        includeGroupByRegex("com\\.android.*")
        includeGroupByRegex("com\\.google.*")
        includeGroupByRegex("androidx.*")
      }
    }
    mavenCentral()
    gradlePluginPortal()
  }
}

plugins { id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0" }

dependencyResolutionManagement {
  repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
  repositories {
    google()
    mavenCentral()
  }
}

rootProject.name = "valdevra-android-studio-sdk"

include(":app")
include(":valdevra-android-studio-sdk")
include(":vasdk-core")
include(":vasdk-concurrency")
include(":vasdk-runtime")
include(":vasdk-architecture")
include(":vasdk-ui")
include(":vasdk-data")
include(":vasdk-network")
include(":vasdk-security")
include(":vasdk-platform")
include(":vasdk-media")
include(":vasdk-hardware")
include(":vasdk-services")
include(":vasdk-ai")
include(":vasdk-testing")
include(":vasdk-tooling")
include(":vasdk-compat")
include(":vasdk-bom")

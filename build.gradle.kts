// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
  alias(libs.plugins.android.application) apply false
  alias(libs.plugins.android.library) apply false
  alias(libs.plugins.kotlin.jvm) apply false
  alias(libs.plugins.kotlin.compose) apply false
  alias(libs.plugins.google.devtools.ksp) apply false
  alias(libs.plugins.secrets) apply false
  alias(libs.plugins.google.services) apply false
}

val vasdkGroup: String by extra("com.valdevra")
val vasdkVersion: String by extra("0.1.0")
val vasdkMinSdk: Int by extra(24)
val vasdkCompileSdk: Int by extra(36)

subprojects {
  tasks.withType<Test>().configureEach {
    val cachedRobolectricDir = file("/home/appuser/.m2/repository/org/robolectric/android-all-instrumented/16-robolectric-13921718-i7")
    if (cachedRobolectricDir.exists()) {
      systemProperty("robolectric.offline", "true")
      systemProperty("robolectric.dependency.dir", cachedRobolectricDir.absolutePath)
    }
  }

  plugins.withId("maven-publish") {
    extensions.configure<org.gradle.api.publish.PublishingExtension> {
      publications.withType<org.gradle.api.publish.maven.MavenPublication>().configureEach {
        pom {
          url.set("https://github.com/valdevra/valdevra-android-studio-sdk")
          licenses {
            license {
              name.set("The Apache License, Version 2.0")
              url.set("https://www.apache.org/licenses/LICENSE-2.0.txt")
              distribution.set("repo")
            }
          }
          developers {
            developer {
              id.set("valdevra")
              name.set("Valdevra")
              email.set("valdevra0@gmail.com")
              organization.set("Valdevra")
              organizationUrl.set("https://github.com/valdevra")
            }
          }
          scm {
            connection.set("scm:git:git://github.com/valdevra/valdevra-android-studio-sdk.git")
            developerConnection.set("scm:git:ssh://git@github.com/valdevra/valdevra-android-studio-sdk.git")
            url.set("https://github.com/valdevra/valdevra-android-studio-sdk")
          }
        }
      }
    }
  }
}

abstract class VasdkVerifyArchitectureTask : DefaultTask() {
  @get:org.gradle.api.tasks.Classpath
  abstract val toolingClasspath: ConfigurableFileCollection

  @get:org.gradle.api.tasks.Input
  abstract val workspaceRootPath: Property<String>

  @org.gradle.api.tasks.TaskAction
  fun verify() {
    val urls = toolingClasspath.files.filter { it.exists() }.map { it.toURI().toURL() }.toTypedArray()
    java.net.URLClassLoader(urls, javaClass.classLoader).use { loader ->
      val validatorClass = loader.loadClass("com.valdevra.vas.tooling.VasdkArchitectureValidator")
      val validator = validatorClass.getField("INSTANCE").get(null)
      val auditMethod = validatorClass.getMethod("auditWorkspace", java.io.File::class.java, Long::class.javaPrimitiveType)
      val result = auditMethod.invoke(validator, java.io.File(workspaceRootPath.get()), 512L * 1024L)
      val resultClass = result::class.java
      @Suppress("UNCHECKED_CAST")
      val modules = resultClass.getMethod("getModules").invoke(result) as List<Any>
      modules.forEach { mod ->
        val modCls = mod::class.java
        val name = modCls.getMethod("getModuleName").invoke(mod)
        val deps = modCls.getMethod("getProjectDependencies").invoke(mod)
        val bytes = modCls.getMethod("getArtifactBytes").invoke(mod)
        val budgetOk = modCls.getMethod("getWithinBudget").invoke(mod)
        logger.lifecycle("[VASDK Doctor] $name deps=$deps artifact=${bytes}B budgetOk=$budgetOk")
      }
      val passed = resultClass.getMethod("getPassed").invoke(result) as Boolean
      if (!passed) {
        val cycles = resultClass.getMethod("getCycles").invoke(result)
        val violations = resultClass.getMethod("getViolations").invoke(result)
        throw GradleException("VASDK Architecture check failed:\nCycles: $cycles\nViolations: $violations")
      }
    }
  }
}

abstract class VasdkAnalyzeCapabilitiesTask : DefaultTask() {
  @get:org.gradle.api.tasks.Classpath
  abstract val toolingClasspath: ConfigurableFileCollection

  @get:org.gradle.api.tasks.Input
  abstract val projectDirectoryPaths: ListProperty<String>

  @org.gradle.api.tasks.TaskAction
  fun analyze() {
    val urls = toolingClasspath.files.filter { it.exists() }.map { it.toURI().toURL() }.toTypedArray()
    java.net.URLClassLoader(urls, javaClass.classLoader).use { loader ->
      val analyzerClass = loader.loadClass("com.valdevra.vas.tooling.VasdkBuildCapabilityAnalyzer")
      val analyzer = analyzerClass.getField("INSTANCE").get(null)
      val analyzeMethod = analyzerClass.getMethod("analyzeProject", java.io.File::class.java)
      projectDirectoryPaths.get().forEach { path ->
        val report = analyzeMethod.invoke(analyzer, java.io.File(path))
        val repCls = report::class.java
        @Suppress("UNCHECKED_CAST")
        val declared = repCls.getMethod("getDeclaredVasdkModules").invoke(report) as List<String>
        @Suppress("UNCHECKED_CAST")
        val used = repCls.getMethod("getUsedVasdkModules").invoke(report) as List<String>
        if (declared.isNotEmpty() || used.isNotEmpty()) {
          val projName = repCls.getMethod("getProjectName").invoke(report)
          val unused = repCls.getMethod("getUnusedDeclaredModules").invoke(report)
          val undeclared = repCls.getMethod("getUndeclaredUsedModules").invoke(report)
          logger.lifecycle("[VASDK Capabilities] $projName declared=$declared used=$used unused=$unused undeclared=$undeclared")
        }
      }
    }
  }
}

tasks.register<VasdkVerifyArchitectureTask>("vasdkVerifyArchitecture") {
  group = "verification"
  description = "Verifies VASDK module independence, acyclic dependency DAG, consumer-rules.pro, and footprint budgets."
  outputs.upToDateWhen { false }
  workspaceRootPath.set(layout.projectDirectory.asFile.absolutePath)
  toolingClasspath.from(
    project(":vasdk-tooling").tasks.named("jar"),
    project(":vasdk-core").tasks.named("jar"),
  )
}

tasks.register<VasdkAnalyzeCapabilitiesTask>("vasdkAnalyzeCapabilities") {
  group = "verification"
  description = "Analyzes declared vs actually imported VASDK capabilities per module/app."
  outputs.upToDateWhen { false }
  projectDirectoryPaths.set(allprojects.map { it.projectDir.absolutePath })
  toolingClasspath.from(
    project(":vasdk-tooling").tasks.named("jar"),
    project(":vasdk-core").tasks.named("jar"),
  )
}

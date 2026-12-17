package com.valdevra.vas.tooling

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class VasdkToolingTest {

  @Test
  fun `architecture validator audits live VASDK workspace with zero cycles or forbidden deps`() {
    var cursor: File? = File(".").canonicalFile
    while (cursor != null && !File(cursor, "settings.gradle.kts").exists()) {
      cursor = cursor.parentFile
    }
    val root = cursor ?: error("Could not locate VASDK workspace root")

    val audit = VasdkArchitectureValidator.auditWorkspace(root)
    assertTrue("Expected >= 16 SDK modules audited, got ${audit.modules.size}", audit.modules.size >= 16)
    assertTrue("Detected cycles: ${audit.cycles}", audit.cycles.isEmpty())
    assertTrue("Detected violations: ${audit.violations}", audit.violations.isEmpty())
    assertTrue(audit.modules.all { it.forbiddenSourceImports.isEmpty() })
    assertTrue(audit.passed)

    val coreApi = VasdkApiSurfaceScanner.scanModule(File(root, "vasdk-core"))
    assertTrue(coreApi.publicDeclarations.contains("com.valdevra.vas.core.VasdkConfig"))
    assertTrue(coreApi.publicDeclarations.contains("com.valdevra.vas.core.VasdkResult"))

    // Every Android library :vasdk-* module must ship consumer-rules.pro
    val androidModules = root.listFiles { f -> f.isDirectory && f.name.startsWith("vasdk-") }
      ?.filter { File(it, "build.gradle.kts").readText().contains("android.library") }
      .orEmpty()
    assertTrue(androidModules.size >= 12)
    assertTrue(androidModules.all { File(it, "consumer-rules.pro").exists() })
  }

  @Test
  fun `module scaffolder creates compliant SDK module layout`() {
    val tempRoot = Files.createTempDirectory("vasdk-scaffold-test").toFile()
    try {
      val created = VasdkModuleScaffolder.generateModule(tempRoot, "vasdk-analytics", "analytics").getOrThrow()
      assertTrue(File(created, "build.gradle.kts").exists())
      assertTrue(File(created, "src/main/kotlin/com/valdevra/vas/analytics/ModuleInfo.kt").exists())
      assertTrue(File(created, "src/test/kotlin/com/valdevra/vas/analytics/ModuleInfoTest.kt").exists())

      val androidMod = VasdkModuleScaffolder.generateModule(
        tempRoot,
        "vasdk-widgets",
        "widgets",
        isAndroidLibrary = true,
      ).getOrThrow()
      assertTrue(File(androidMod, "consumer-rules.pro").exists())
      assertTrue(File(androidMod, "build.gradle.kts").readText().contains("android.library"))
    } finally {
      tempRoot.deleteRecursively()
    }
  }

  @Test
  fun `capability analyzer detects declared, used, and unused VASDK modules`() {
    val tempRoot = Files.createTempDirectory("vasdk-cap-analyzer").toFile()
    try {
      val appDir = File(tempRoot, "sample-app").apply { mkdirs() }
      File(appDir, "build.gradle.kts").writeText(
        """
        dependencies {
          implementation(project(":vasdk-core"))
          implementation(project(":vasdk-ui"))
          implementation("com.valdevra:vasdk-network:0.1.0")
        }
        """.trimIndent(),
      )
      val srcDir = File(appDir, "src/main/kotlin/com/sample").apply { mkdirs() }
      File(srcDir, "Sample.kt").writeText(
        """
        package com.sample
        import com.valdevra.vas.core.VasdkResult
        import com.valdevra.vas.ui.VasdkHostView
        class Sample
        """.trimIndent(),
      )

      val report = VasdkBuildCapabilityAnalyzer.analyzeProject(appDir)
      assertEquals(listOf(":vasdk-core", ":vasdk-network", ":vasdk-ui"), report.declaredVasdkModules)
      assertEquals(listOf(":vasdk-core", ":vasdk-ui"), report.usedVasdkModules)
      assertEquals(listOf(":vasdk-network"), report.unusedDeclaredModules)
      assertTrue(report.undeclaredUsedModules.isEmpty())
    } finally {
      tempRoot.deleteRecursively()
    }
  }

  @Test
  fun `doctor gradle plugin executes cleanly under configuration cache`() {
    val tempRoot = Files.createTempDirectory("vasdk-doctor-cc").toFile()
    try {
      File(tempRoot, "settings.gradle.kts").writeText(
        """
        rootProject.name = "doctor-cc-test"
        """.trimIndent(),
      )
      File(tempRoot, "build.gradle.kts").writeText(
        """
        plugins {
          id("com.valdevra.vas.doctor")
        }
        """.trimIndent(),
      )
      val appSrc = File(tempRoot, "src/main/kotlin/com/demo").apply { mkdirs() }
      File(appSrc, "Main.kt").writeText("package com.demo\nimport com.valdevra.vas.core.VasdkResult\nclass Main\n")

      val result = org.gradle.testkit.runner.GradleRunner.create()
        .withProjectDir(tempRoot)
        .withPluginClasspath()
        .withArguments("vasdkVerifyArchitecture", "vasdkAnalyzeCapabilities", "--configuration-cache")
        .build()

      assertTrue(result.output.contains("[VASDK Capabilities]"))
      assertTrue(result.output.contains("undeclared=[:vasdk-core]"))
    } finally {
      tempRoot.deleteRecursively()
    }
  }
}

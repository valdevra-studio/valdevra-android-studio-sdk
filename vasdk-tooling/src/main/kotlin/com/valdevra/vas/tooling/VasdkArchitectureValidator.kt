package com.valdevra.vas.tooling

import com.valdevra.vas.core.VasdkError
import com.valdevra.vas.core.VasdkResult
import java.io.File

data class VasdkModuleAuditReport(
  val moduleName: String,
  val projectDependencies: List<String>,
  val forbiddenExternalDeps: List<String>,
  val forbiddenSourceImports: List<String>,
  val artifactBytes: Long,
  val withinBudget: Boolean,
)

data class VasdkWorkspaceAuditResult(
  val modules: List<VasdkModuleAuditReport>,
  val cycles: List<String>,
  val violations: List<String>,
) {
  val passed: Boolean get() = cycles.isEmpty() && violations.isEmpty()
}

data class VasdkApiSurfaceReport(
  val moduleName: String,
  val publicDeclarations: List<String>,
)

/**
 * Enforces VASDK's non-negotiable engineering constitution across all SDK modules:
 * 1) Zero forbidden third-party or AndroidX/Compose runtime dependencies in :vasdk-* build scripts.
 * 2) Zero forbidden import statements inside :vasdk-* main Kotlin/Java source trees.
 * 3) Strictly acyclic internal module dependency DAG.
 * 4) Lightweight compiled artifact size budgets.
 */
object VasdkArchitectureValidator {

  private val forbiddenPrefixes = listOf(
    "androidx.",
    "com.squareup.",
    "io.reactivex.",
    "com.google.dagger",
    "dagger.",
    "io.insert-koin",
    "org.jetbrains.compose",
    "com.google.android.material",
  )

  private val projectDepRegex = Regex("""(?:api|implementation)\s*\(\s*project\(\s*":([^"]+)"\s*\)\s*\)""")
  private val externalDepRegex = Regex("""(?:api|implementation)\s*\(\s*([^)]+)\s*\)""", setOf(RegexOption.MULTILINE))
  private val importLineRegex = Regex("""^\s*import\s+([A-Za-z0-9_.*]+)""")

  fun auditWorkspace(
    workspaceRoot: File,
    maxModuleBytes: Long = 512L * 1024L,
  ): VasdkWorkspaceAuditResult {
    val sdkDirs = workspaceRoot.listFiles { f ->
      f.isDirectory &&
        (f.name.startsWith("vasdk-") || f.name == "valdevra-android-studio-sdk") &&
        File(f, "build.gradle.kts").exists()
    }?.sortedBy { it.name }.orEmpty()

    val reports = mutableListOf<VasdkModuleAuditReport>()
    val violations = mutableListOf<String>()
    val graph = mutableMapOf<String, List<String>>()

    for (dir in sdkDirs) {
      val name = dir.name
      val buildText = File(dir, "build.gradle.kts").readText()

      val projDeps = projectDepRegex.findAll(buildText).map { it.groupValues[1] }.toList()
      graph[name] = projDeps

      if (name == "vasdk-core" && projDeps.isNotEmpty()) {
        violations.add(":vasdk-core must have zero internal module dependencies, found $projDeps")
      }

      val forbiddenFound = mutableListOf<String>()
      for (match in externalDepRegex.findAll(buildText)) {
        val raw = match.groupValues[1].trim()
        if (raw.startsWith("project(")) continue
        if (forbiddenPrefixes.any { raw.contains(it, ignoreCase = true) }) {
          forbiddenFound.add(raw)
        }
      }
      if (forbiddenFound.isNotEmpty()) {
        violations.add(":$name contains forbidden external dependencies: $forbiddenFound")
      }

      val forbiddenImports = scanForbiddenImports(File(dir, "src/main"))
      if (forbiddenImports.isNotEmpty()) {
        violations.add(":$name source files import forbidden packages: $forbiddenImports")
      }

      if (buildText.contains("android.library")) {
        val hasConsumerRules = File(dir, "consumer-rules.pro").exists()
        if (!hasConsumerRules) {
          violations.add(":$name Android library must include consumer-rules.pro")
        }
      }

      val artifactBytes = findArtifactSizeBytes(dir)
      val withinBudget = artifactBytes <= maxModuleBytes
      if (!withinBudget) {
        violations.add(":$name artifact size ($artifactBytes bytes) exceeds budget ($maxModuleBytes bytes)")
      }

      reports.add(
        VasdkModuleAuditReport(
          moduleName = ":$name",
          projectDependencies = projDeps.map { ":$it" },
          forbiddenExternalDeps = forbiddenFound,
          forbiddenSourceImports = forbiddenImports,
          artifactBytes = artifactBytes,
          withinBudget = withinBudget,
        ),
      )
    }

    val cycles = detectCycles(graph)
    return VasdkWorkspaceAuditResult(reports, cycles, violations)
  }

  private fun scanForbiddenImports(srcMainDir: File): List<String> {
    if (!srcMainDir.exists()) return emptyList()
    val hits = mutableSetOf<String>()
    srcMainDir.walkTopDown()
      .filter { it.isFile && (it.extension == "kt" || it.extension == "java") }
      .forEach { file ->
        file.forEachLine { line ->
          val m = importLineRegex.find(line) ?: return@forEachLine
          val imported = m.groupValues[1]
          if (forbiddenPrefixes.any { imported.startsWith(it, ignoreCase = true) }) {
            hits.add("${file.name}:$imported")
          }
        }
      }
    return hits.sorted()
  }

  private fun findArtifactSizeBytes(moduleDir: File): Long {
    val outputs = File(moduleDir, "build/outputs/aar")
    if (outputs.exists()) {
      val aars = outputs.listFiles { _, n -> n.endsWith(".aar") }.orEmpty()
      val releaseAar = aars.firstOrNull { it.name.endsWith("-release.aar") }
      val chosen = releaseAar ?: aars.firstOrNull()
      if (chosen != null) return chosen.length()
    }
    val libs = File(moduleDir, "build/libs")
    if (libs.exists()) {
      val jar = libs.listFiles { _, n -> n.endsWith(".jar") && !n.endsWith("-sources.jar") }?.firstOrNull()
      if (jar != null) return jar.length()
    }
    return 0L
  }

  private fun detectCycles(graph: Map<String, List<String>>): List<String> {
    val state = mutableMapOf<String, Int>() // 0=unvisited, 1=visiting, 2=done
    val cycles = mutableListOf<String>()

    fun dfs(node: String, path: MutableList<String>) {
      state[node] = 1
      path.add(node)
      for (next in graph[node].orEmpty()) {
        when (state[next] ?: 0) {
          1 -> cycles.add((path + next).joinToString(" -> "))
          0 -> if (graph.containsKey(next)) dfs(next, path)
        }
      }
      path.removeAt(path.lastIndex)
      state[node] = 2
    }

    for (node in graph.keys) {
      if ((state[node] ?: 0) == 0) dfs(node, mutableListOf())
    }
    return cycles
  }
}

/**
 * Extracts public Kotlin top-level API declarations across VASDK modules for binary/API governance auditing.
 */
object VasdkApiSurfaceScanner {
  private val declRegex = Regex(
    """^(?:sealed\s+|data\s+|abstract\s+|open\s+|enum\s+|annotation\s+|fun\s+|inline\s+)*(?:class|interface|object|fun|typealias)\s+([A-Za-z_][A-Za-z0-9_]*)""",
  )

  fun scanModule(moduleDir: File): VasdkApiSurfaceReport {
    val srcMain = File(moduleDir, "src/main")
    val decls = mutableListOf<String>()
    if (srcMain.exists()) {
      srcMain.walkTopDown()
        .filter { it.isFile && it.extension == "kt" }
        .sortedBy { it.name }
        .forEach { file ->
          var pkg = ""
          file.forEachLine { raw ->
            val line = raw.trim()
            if (line.startsWith("package ")) {
              pkg = line.removePrefix("package ").trim()
            } else if (raw.isNotEmpty() && !raw.first().isWhitespace() &&
              !line.startsWith("private ") && !line.startsWith("internal ") &&
              !line.startsWith("protected ")
            ) {
              val m = declRegex.find(line)
              if (m != null) {
                val symbol = m.groupValues[1]
                decls.add(if (pkg.isNotEmpty()) "$pkg.$symbol" else symbol)
              }
            }
          }
        }
    }
    return VasdkApiSurfaceReport(":${moduleDir.name}", decls.distinct().sorted())
  }
}

/**
 * Generates new compliant VASDK extension module skeletons on disk.
 */
object VasdkModuleScaffolder {
  fun generateModule(
    workspaceRoot: File,
    moduleName: String,
    packageSuffix: String,
    isAndroidLibrary: Boolean = false,
  ): VasdkResult<File> {
    val cleanName = moduleName.trim().lowercase()
    if (!cleanName.matches(Regex("^vasdk-[a-z0-9-]+$"))) {
      return VasdkResult.Failure(VasdkError.Validation("Module name must match vasdk-<name>: $moduleName"))
    }
    val dir = File(workspaceRoot, cleanName)
    if (dir.exists()) {
      return VasdkResult.Failure(VasdkError.State("Module directory already exists: ${dir.name}"))
    }
    val srcDir = File(dir, "src/main/kotlin/com/valdevra/vas/$packageSuffix").apply { mkdirs() }
    val testDir = File(dir, "src/test/kotlin/com/valdevra/vas/$packageSuffix").apply { mkdirs() }

    if (isAndroidLibrary) {
      File(dir, "consumer-rules.pro").writeText("-keepattributes Signature,InnerClasses,EnclosingMethod\n")
      File(dir, "build.gradle.kts").writeText(
        """
        plugins {
          alias(libs.plugins.android.library)
          `maven-publish`
        }
        android {
          namespace = "com.valdevra.vas.$packageSuffix"
          compileSdk = rootProject.extra["vasdkCompileSdk"] as Int
          defaultConfig {
            minSdk = rootProject.extra["vasdkMinSdk"] as Int
            consumerProguardFiles("consumer-rules.pro")
          }
          compileOptions {
            sourceCompatibility = JavaVersion.VERSION_11
            targetCompatibility = JavaVersion.VERSION_11
          }
        }
        dependencies {
          api(project(":vasdk-core"))
          testImplementation(libs.junit)
        }
        """.trimIndent() + "\n",
      )
    } else {
      File(dir, "build.gradle.kts").writeText(
        """
        plugins {
          alias(libs.plugins.kotlin.jvm)
          `maven-publish`
        }
        dependencies {
          api(project(":vasdk-core"))
          testImplementation(libs.junit)
        }
        """.trimIndent() + "\n",
      )
    }
    File(srcDir, "ModuleInfo.kt").writeText(
      "package com.valdevra.vas.$packageSuffix\n\nobject ModuleInfo { const val NAME = \"$cleanName\" }\n",
    )
    File(testDir, "ModuleInfoTest.kt").writeText(
      "package com.valdevra.vas.$packageSuffix\n\nimport org.junit.Assert.assertEquals\nimport org.junit.Test\n\nclass ModuleInfoTest { @Test fun nameMatches() { assertEquals(\"$cleanName\", ModuleInfo.NAME) } }\n",
    )
    return VasdkResult.Success(dir)
  }
}

data class VasdkCapabilityUsageReport(
  val projectName: String,
  val declaredVasdkModules: List<String>,
  val usedVasdkModules: List<String>,
  val unusedDeclaredModules: List<String>,
  val undeclaredUsedModules: List<String>,
)

/**
 * Static analyzer that scans a module/application's Gradle configuration and Kotlin/Java source
 * imports to verify declared VASDK dependencies against actually used VASDK capabilities.
 */
object VasdkBuildCapabilityAnalyzer {
  private val gradleProjectDepRegex = Regex("""(?:api|implementation)\s*\(\s*project\(\s*":(vasdk-[a-z0-9-]+|valdevra-android-studio-sdk)"\s*\)\s*\)""")
  private val gradleMavenDepRegex = Regex("""com\.valdevra:(vasdk-[a-z0-9-]+|valdevra-android-studio-sdk(?:-bom)?)""")
  private val vasdkImportRegex = Regex("""^\s*import\s+com\.valdevra\.vas\.([a-z0-9_]+)""")

  fun analyzeProject(projectDir: File): VasdkCapabilityUsageReport {
    val buildFile = File(projectDir, "build.gradle.kts")
    val declared = linkedSetOf<String>()
    if (buildFile.exists()) {
      val text = buildFile.readText()
      gradleProjectDepRegex.findAll(text).forEach { declared.add(":${it.groupValues[1]}") }
      gradleMavenDepRegex.findAll(text).forEach { declared.add(":${it.groupValues[1]}") }
    }

    val used = linkedSetOf<String>()
    val srcMain = File(projectDir, "src/main")
    if (srcMain.exists()) {
      srcMain.walkTopDown()
        .filter { it.isFile && (it.extension == "kt" || it.extension == "java") }
        .forEach { file ->
          file.forEachLine { line ->
            val match = vasdkImportRegex.find(line) ?: return@forEachLine
            val pkg = match.groupValues[1]
            used.add(":vasdk-$pkg")
          }
        }
    }

    val declaredList = declared.sorted()
    val usedList = used.sorted()
    // Exclude BOM and umbrella SDK exports from unused warnings
    val isUmbrella = projectDir.name == "valdevra-android-studio-sdk"
    val unused = if (isUmbrella) {
      emptyList()
    } else {
      declaredList.filter {
        it != ":vasdk-bom" &&
          it != ":valdevra-android-studio-sdk" &&
          it != ":valdevra-android-studio-sdk-bom" &&
          !used.contains(it)
      }
    }
    val undeclared = usedList.filter {
      ":${projectDir.name}" != it &&
        !declared.contains(it) &&
        !declared.contains(":valdevra-android-studio-sdk")
    }

    return VasdkCapabilityUsageReport(
      projectName = ":${projectDir.name}",
      declaredVasdkModules = declaredList,
      usedVasdkModules = usedList,
      unusedDeclaredModules = unused,
      undeclaredUsedModules = undeclared,
    )
  }
}

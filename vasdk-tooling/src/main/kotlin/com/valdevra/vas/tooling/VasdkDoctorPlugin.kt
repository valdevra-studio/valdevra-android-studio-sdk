package com.valdevra.vas.tooling

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.TaskAction
import java.io.File

abstract class VasdkDoctorVerifyArchitectureTask : DefaultTask() {
  @get:Input
  abstract val workspaceRootPath: Property<String>

  @TaskAction
  fun verify() {
    val result = VasdkArchitectureValidator.auditWorkspace(File(workspaceRootPath.get()))
    result.modules.forEach { mod ->
      logger.lifecycle(
        "[VASDK Doctor] ${mod.moduleName} deps=${mod.projectDependencies} artifact=${mod.artifactBytes}B budgetOk=${mod.withinBudget}",
      )
    }
    if (!result.passed) {
      throw GradleException(
        "VASDK Architecture check failed:\nCycles: ${result.cycles}\nViolations: ${result.violations}",
      )
    }
  }
}

abstract class VasdkDoctorAnalyzeCapabilitiesTask : DefaultTask() {
  @get:Input
  abstract val projectDirectoryPaths: ListProperty<String>

  @TaskAction
  fun analyze() {
    projectDirectoryPaths.get().forEach { path ->
      val report = VasdkBuildCapabilityAnalyzer.analyzeProject(File(path))
      if (report.declaredVasdkModules.isNotEmpty() || report.usedVasdkModules.isNotEmpty()) {
        logger.lifecycle(
          "[VASDK Capabilities] ${report.projectName} declared=${report.declaredVasdkModules} used=${report.usedVasdkModules} unused=${report.unusedDeclaredModules} undeclared=${report.undeclaredUsedModules}",
        )
      }
    }
  }
}

/**
 * Gradle Doctor plugin registering `vasdkVerifyArchitecture` and `vasdkAnalyzeCapabilities` tasks.
 */
class VasdkDoctorPlugin : Plugin<Project> {
  override fun apply(target: Project) {
    target.tasks.register("vasdkVerifyArchitecture", VasdkDoctorVerifyArchitectureTask::class.java) { task ->
      task.group = "verification"
      task.description = "Verifies VASDK module independence, acyclic dependency DAG, and footprint budgets."
      task.outputs.upToDateWhen { false }
      task.workspaceRootPath.set(target.rootDir.absolutePath)
    }

    target.tasks.register("vasdkAnalyzeCapabilities", VasdkDoctorAnalyzeCapabilitiesTask::class.java) { task ->
      task.group = "verification"
      task.description = "Analyzes declared vs actually imported VASDK capabilities per module/app."
      task.outputs.upToDateWhen { false }
      task.projectDirectoryPaths.set(target.allprojects.map { it.projectDir.absolutePath })
    }
  }
}

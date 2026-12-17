package com.valdevra.vas.compat

import com.valdevra.vas.core.VasdkError
import com.valdevra.vas.core.VasdkResult
import com.valdevra.vas.data.VasdkJson
import org.json.JSONObject

enum class VasdkNpmCompatibilityLevel {
  DIRECTLY_SUPPORTED,
  RUNTIME_ADAPTER,
  NATIVE_BRIDGE,
  REQUIRES_MODIFICATION,
  UNSUPPORTED,
}

enum class VasdkJsModuleFormat {
  ESM,
  COMMONJS,
  DUAL,
  UNKNOWN,
}

data class VasdkNpmPackageManifest(
  val name: String,
  val version: String,
  val moduleFormat: VasdkJsModuleFormat,
  val entryPoint: String?,
  val hasExportsMap: Boolean,
  val dependencies: Map<String, String>,
  val peerDependencies: Map<String, String>,
  val hasGypOrNativeInstall: Boolean,
)

data class VasdkNpmCompatibilityReport(
  val manifest: VasdkNpmPackageManifest,
  val level: VasdkNpmCompatibilityLevel,
  val requiredShims: List<String>,
  val bridgeCandidates: List<String>,
  val blockers: List<String>,
  val summary: String,
)

/**
 * Classifies JavaScript/TypeScript/npm packages and source modules against VASDK compatibility contracts.
 */
object VasdkNpmCompatibilityAnalyzer {

  private val unsupportedApis = setOf("child_process", "cluster", "worker_threads", "v8", "vm", "dgram", "net", "tls")
  private val adapterApis = setOf("crypto", "events", "buffer", "url", "querystring", "util", "stream", "timers")
  private val bridgeApis = setOf("fs", "path", "os", "http", "https")
  private val domGlobals = listOf("window.", "document.", "localStorage", "IndexedDB", "HTMLCanvasElement")

  fun parsePackageJson(rawJson: String): VasdkResult<VasdkNpmPackageManifest> =
    VasdkJson.parseObject(rawJson).flatMap { obj ->
      val name = obj.optString("name", "").trim()
      if (name.isEmpty()) {
        return@flatMap VasdkResult.Failure(VasdkError.Validation("package.json missing required 'name'"))
      }
      val version = obj.optString("version", "0.0.0").trim()
      val typeField = obj.optString("type", "").lowercase()
      val main = obj.optString("main", "").ifBlank { null }
      val moduleEntry = obj.optString("module", "").ifBlank { null }
      val exportsObj = obj.opt("exports")
      val hasExports = exportsObj != null && exportsObj != JSONObject.NULL

      val format = when {
        moduleEntry != null && main != null -> VasdkJsModuleFormat.DUAL
        typeField == "module" || (moduleEntry != null && main == null) -> VasdkJsModuleFormat.ESM
        typeField == "commonjs" || main?.endsWith(".cjs") == true -> VasdkJsModuleFormat.COMMONJS
        main != null -> VasdkJsModuleFormat.COMMONJS
        else -> VasdkJsModuleFormat.UNKNOWN
      }

      val deps = readStringMap(obj.optJSONObject("dependencies"))
      val peers = readStringMap(obj.optJSONObject("peerDependencies"))
      val scripts = readStringMap(obj.optJSONObject("scripts"))
      val gyp = obj.optBoolean("gypfile", false) ||
        scripts.values.any { it.contains("node-gyp", ignoreCase = true) || it.contains("prebuild", ignoreCase = true) } ||
        deps.keys.any { it == "node-gyp" || it == "bindings" || it == "nan" || it == "ffi-napi" }

      VasdkResult.Success(
        VasdkNpmPackageManifest(
          name = name,
          version = version,
          moduleFormat = format,
          entryPoint = moduleEntry ?: main,
          hasExportsMap = hasExports,
          dependencies = deps,
          peerDependencies = peers,
          hasGypOrNativeInstall = gyp,
        ),
      )
    }

  fun analyze(
    packageJson: String,
    sourceSnippet: String = "",
    importedModules: Set<String> = emptySet(),
  ): VasdkResult<VasdkNpmCompatibilityReport> =
    parsePackageJson(packageJson).map { manifest ->
      val detectedImports = LinkedHashSet<String>(importedModules)
      Regex("""require\s*\(\s*['"]([^'"]+)['"]\s*\)""").findAll(sourceSnippet).forEach {
        detectedImports.add(it.groupValues[1].removePrefix("node:"))
      }
      Regex("""import\s+[^'"]*['"]([^'"]+)['"]""").findAll(sourceSnippet).forEach {
        detectedImports.add(it.groupValues[1].removePrefix("node:"))
      }
      Regex("""\bimport\s*\(\s*['"]([^'"]+)['"]\s*\)""").findAll(sourceSnippet).forEach {
        detectedImports.add(it.groupValues[1].removePrefix("node:"))
      }

      val normalizedImports = detectedImports.map { it.substringBefore('/') }.toSet()
      val blockers = mutableListOf<String>()
      val shims = mutableListOf<String>()
      val bridges = mutableListOf<String>()

      if (manifest.hasGypOrNativeInstall || sourceSnippet.contains(".node")) {
        blockers.add("Native C/C++ Node addon / node-gyp binding detected")
      }
      for (mod in normalizedImports) {
        when (mod) {
          in unsupportedApis -> blockers.add("Unsupported Node runtime module '$mod'")
          in bridgeApis -> bridges.add(mod)
          in adapterApis -> shims.add(mod)
        }
      }
      if (sourceSnippet.contains("Buffer.") || sourceSnippet.contains("new Buffer")) {
        if ("buffer" !in shims) shims.add("buffer")
      }
      if (sourceSnippet.contains("process.env")) {
        shims.add("process.env")
      }

      val domHits = domGlobals.filter { sourceSnippet.contains(it) }
      if (domHits.isNotEmpty()) {
        blockers.add("Browser DOM dependency detected: ${domHits.joinToString()}")
      }

      val level = when {
        manifest.hasGypOrNativeInstall || normalizedImports.any { it in unsupportedApis } ->
          VasdkNpmCompatibilityLevel.UNSUPPORTED
        domHits.isNotEmpty() ->
          VasdkNpmCompatibilityLevel.REQUIRES_MODIFICATION
        bridges.isNotEmpty() ->
          VasdkNpmCompatibilityLevel.NATIVE_BRIDGE
        shims.isNotEmpty() || manifest.moduleFormat == VasdkJsModuleFormat.COMMONJS ->
          VasdkNpmCompatibilityLevel.RUNTIME_ADAPTER
        else ->
          VasdkNpmCompatibilityLevel.DIRECTLY_SUPPORTED
      }

      val summary = when (level) {
        VasdkNpmCompatibilityLevel.DIRECTLY_SUPPORTED -> "Pure JS/TS package compatible directly with VASDK JS host"
        VasdkNpmCompatibilityLevel.RUNTIME_ADAPTER -> "Supported via VASDK lightweight JS runtime shims (${shims.ifEmpty { listOf(manifest.moduleFormat.name) }.joinToString()})"
        VasdkNpmCompatibilityLevel.NATIVE_BRIDGE -> "Requires VasdkNativeModuleRegistry bridge for: ${bridges.joinToString()}"
        VasdkNpmCompatibilityLevel.REQUIRES_MODIFICATION -> "Requires refactoring away from browser-specific globals: ${domHits.joinToString()}"
        VasdkNpmCompatibilityLevel.UNSUPPORTED -> "Unsupported native binary / OS-process runtime dependencies"
      }

      VasdkNpmCompatibilityReport(
        manifest = manifest,
        level = level,
        requiredShims = shims.distinct().sorted(),
        bridgeCandidates = bridges.distinct().sorted(),
        blockers = blockers.distinct(),
        summary = summary,
      )
    }

  private fun readStringMap(obj: JSONObject?): Map<String, String> {
    if (obj == null) return emptyMap()
    val out = LinkedHashMap<String, String>()
    val keys = obj.keys()
    while (keys.hasNext()) {
      val k = keys.next()
      out[k] = obj.optString(k, "")
    }
    return out
  }
}

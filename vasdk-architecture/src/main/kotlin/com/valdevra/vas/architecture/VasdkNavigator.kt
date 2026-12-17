package com.valdevra.vas.architecture

import android.net.Uri
import com.valdevra.vas.concurrency.VasdkMutableState
import com.valdevra.vas.concurrency.VasdkObservable
import com.valdevra.vas.runtime.VasdkStateStore

data class VasdkNavEntry(
  val route: String,
  val arguments: Map<String, String> = emptyMap(),
  val id: Long = System.nanoTime(),
) {
  fun arg(key: String): String? = arguments[key]
  fun intArg(key: String, defaultValue: Int = 0): Int = arguments[key]?.toIntOrNull() ?: defaultValue
}

data class VasdkBackStackState(
  val entries: List<VasdkNavEntry>,
) {
  val current: VasdkNavEntry? get() = entries.lastOrNull()
  val canPop: Boolean get() = entries.size > 1
}

sealed class VasdkNavGuardDecision {
  data object Allow : VasdkNavGuardDecision()
  data class Cancel(val reason: String = "Navigation blocked by guard") : VasdkNavGuardDecision()
  data class Redirect(val route: String, val arguments: Map<String, String> = emptyMap()) : VasdkNavGuardDecision()
}

fun interface VasdkNavigationGuard {
  fun evaluate(from: VasdkNavEntry?, targetRoute: String, arguments: Map<String, String>): VasdkNavGuardDecision
}

/**
 * Independent back-stack and deep-link URI navigator owned by VASDK Architecture.
 */
class VasdkNavigator(initialRoute: String, initialArgs: Map<String, String> = emptyMap()) {
  private val backStackState = VasdkMutableState(
    VasdkBackStackState(listOf(VasdkNavEntry(initialRoute, initialArgs))),
  )
  private val deepLinkPatterns = LinkedHashMap<String, String>() // template -> route
  private val guards = java.util.concurrent.CopyOnWriteArrayList<VasdkNavigationGuard>()

  val state: VasdkObservable<VasdkBackStackState> get() = backStackState
  val current: VasdkNavEntry? get() = backStackState.value.current
  val canGoBack: Boolean get() = backStackState.value.canPop

  fun addGuard(guard: VasdkNavigationGuard): com.valdevra.vas.core.VasdkDisposable {
    guards.add(guard)
    return com.valdevra.vas.core.VasdkDisposable { guards.remove(guard) }
  }

  private fun resolveWithGuards(
    from: VasdkNavEntry?,
    route: String,
    arguments: Map<String, String>,
  ): Pair<String, Map<String, String>>? {
    var targetRoute = route
    var targetArgs = arguments
    for (guard in guards) {
      when (val decision = guard.evaluate(from, targetRoute, targetArgs)) {
        is VasdkNavGuardDecision.Allow -> Unit
        is VasdkNavGuardDecision.Cancel -> return null
        is VasdkNavGuardDecision.Redirect -> {
          targetRoute = decision.route
          targetArgs = decision.arguments
        }
      }
    }
    return targetRoute to targetArgs
  }

  fun navigate(route: String, arguments: Map<String, String> = emptyMap(), singleTop: Boolean = false): Boolean {
    val resolved = resolveWithGuards(current, route, arguments) ?: return false
    val (finalRoute, finalArgs) = resolved
    backStackState.update { currentStack ->
      val top = currentStack.current
      if (singleTop && top != null && top.route == finalRoute) {
        val replaced = currentStack.entries.dropLast(1) + top.copy(arguments = finalArgs)
        VasdkBackStackState(replaced)
      } else {
        VasdkBackStackState(currentStack.entries + VasdkNavEntry(finalRoute, finalArgs))
      }
    }
    return true
  }

  fun replace(route: String, arguments: Map<String, String> = emptyMap()): Boolean {
    val resolved = resolveWithGuards(current, route, arguments) ?: return false
    val (finalRoute, finalArgs) = resolved
    backStackState.update { currentStack ->
      VasdkBackStackState(currentStack.entries.dropLast(1) + VasdkNavEntry(finalRoute, finalArgs))
    }
    return true
  }

  fun popBackStack(): Boolean {
    val stack = backStackState.value
    if (!stack.canPop) return false
    backStackState.set(VasdkBackStackState(stack.entries.dropLast(1)))
    return true
  }

  fun popUpTo(route: String, inclusive: Boolean = false): Boolean {
    val stack = backStackState.value.entries
    val idx = stack.indexOfLast { it.route == route }
    if (idx < 0) return false
    val targetSize = if (inclusive) idx else idx + 1
    if (targetSize <= 0) return false
    backStackState.set(VasdkBackStackState(stack.take(targetSize)))
    return true
  }

  fun registerDeepLink(uriTemplate: String, targetRoute: String) {
    deepLinkPatterns[uriTemplate] = targetRoute
  }

  fun navigateDeepLink(uriString: String): Boolean {
    val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return false
    for ((template, route) in deepLinkPatterns) {
      val args = matchUriTemplate(template, uri)
      if (args != null) {
        return navigate(route, args)
      }
    }
    return false
  }

  fun saveTo(store: VasdkStateStore, key: String = "vasdk_nav_routes") {
    val array = org.json.JSONArray()
    for (entry in backStackState.value.entries) {
      val argsObj = org.json.JSONObject()
      for ((k, v) in entry.arguments) {
        argsObj.put(k, v)
      }
      val item = org.json.JSONObject()
        .put("route", entry.route)
        .put("id", entry.id)
        .put("args", argsObj)
      array.put(item)
    }
    store.putString(key, array.toString())
  }

  fun restoreFrom(store: VasdkStateStore, key: String = "vasdk_nav_routes"): Boolean {
    val raw = store.getString(key)?.takeIf { it.isNotBlank() } ?: return false
    val entries = runCatching {
      val array = org.json.JSONArray(raw)
      buildList {
        for (i in 0 until array.length()) {
          val obj = array.getJSONObject(i)
          val route = obj.getString("route")
          val id = obj.optLong("id", System.nanoTime())
          val argsObj = obj.optJSONObject("args")
          val args = LinkedHashMap<String, String>()
          if (argsObj != null) {
            val keys = argsObj.keys()
            while (keys.hasNext()) {
              val k = keys.next()
              args[k] = argsObj.optString(k, "")
            }
          }
          add(VasdkNavEntry(route = route, arguments = args, id = id))
        }
      }
    }.getOrNull() ?: return false
    if (entries.isEmpty()) return false
    backStackState.set(VasdkBackStackState(entries))
    return true
  }

  private fun matchUriTemplate(template: String, uri: Uri): Map<String, String>? {
    val templateUri = Uri.parse(template)
    if (templateUri.scheme != uri.scheme || templateUri.host != uri.host) return null
    val templateSegments = templateUri.pathSegments
    val actualSegments = uri.pathSegments
    if (templateSegments.size != actualSegments.size) return null

    val extracted = LinkedHashMap<String, String>()
    for (i in templateSegments.indices) {
      val t = templateSegments[i]
      val a = actualSegments[i]
      if (t.startsWith("{") && t.endsWith("}") && t.length > 2) {
        extracted[t.substring(1, t.length - 1)] = a
      } else if (t != a) {
        return null
      }
    }
    for (qName in uri.queryParameterNames) {
      uri.getQueryParameter(qName)?.let { extracted[qName] = it }
    }
    return extracted
  }
}

/**
 * Multi-stack coordinator managing independent per-tab back stacks with state preservation.
 */
class VasdkMultiStackNavigator(
  private val rootStackId: String,
  stackInitialRoutes: Map<String, String>,
) {
  init {
    require(stackInitialRoutes.containsKey(rootStackId)) {
      "stackInitialRoutes must include rootStackId '$rootStackId'"
    }
  }

  private val stacks: LinkedHashMap<String, VasdkNavigator> = LinkedHashMap<String, VasdkNavigator>().apply {
    stackInitialRoutes.forEach { (id, route) -> put(id, VasdkNavigator(route)) }
  }
  private val activeStackIdState = VasdkMutableState(rootStackId)

  val activeStackId: VasdkObservable<String> get() = activeStackIdState
  val currentStack: VasdkNavigator get() = stacks.getValue(activeStackIdState.value)
  val currentEntry: VasdkNavEntry? get() = currentStack.current

  fun stackIds(): List<String> = stacks.keys.toList()

  fun switchStack(stackId: String): Boolean {
    if (!stacks.containsKey(stackId)) return false
    activeStackIdState.set(stackId)
    return true
  }

  fun navigate(route: String, arguments: Map<String, String> = emptyMap(), singleTop: Boolean = false): Boolean =
    currentStack.navigate(route, arguments, singleTop)

  fun popBackStack(): Boolean {
    if (currentStack.popBackStack()) return true
    if (activeStackIdState.value != rootStackId) {
      activeStackIdState.set(rootStackId)
      return true
    }
    return false
  }

  fun saveTo(store: VasdkStateStore, keyPrefix: String = "vasdk_multistack") {
    store.putString("${keyPrefix}_active", activeStackIdState.value)
    stacks.forEach { (id, nav) -> nav.saveTo(store, "${keyPrefix}_$id") }
  }

  fun restoreFrom(store: VasdkStateStore, keyPrefix: String = "vasdk_multistack"): Boolean {
    var restoredAny = false
    stacks.forEach { (id, nav) ->
      if (nav.restoreFrom(store, "${keyPrefix}_$id")) restoredAny = true
    }
    val active = store.getString("${keyPrefix}_active")
    if (active != null && stacks.containsKey(active)) {
      activeStackIdState.set(active)
      restoredAny = true
    }
    return restoredAny
  }
}


package com.valdevra.vas.architecture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VasdkArchitectureTest {

  private class DummyService

  @Test
  fun `container resolves singletons, factories, and child scopes`() {
    val root = VasdkContainer()
    root.singleton { DummyService() }
    val s1 = root.resolve<DummyService>()
    val s2 = root.resolve<DummyService>()
    assertSame(s1, s2)

    val child = root.createScope()
    child.factory { Any() }
    assertNotSame(child.resolve<Any>(), child.resolve<Any>())
    assertSame(s1, child.resolve<DummyService>())
    assertTrue(root.contains<DummyService>())
    assertTrue(root.unregister(DummyService::class.java))
    assertTrue(!root.contains<DummyService>())
  }

  @Test
  fun `navigator manages back stack, deep links, and lossless state persistence`() {
    val nav = VasdkNavigator("home")
    nav.registerDeepLink("vasdk://module/{id}", "detail")

    assertTrue(nav.navigateDeepLink("vasdk://module/vasdk-ui?tab=canvas&filter=a%7Cb"))
    assertEquals("detail", nav.current?.route)
    assertEquals("vasdk-ui", nav.current?.arguments?.get("id"))
    assertEquals("canvas", nav.current?.arguments?.get("tab"))

    val store = com.valdevra.vas.runtime.VasdkStateStore()
    nav.saveTo(store)

    val restored = VasdkNavigator("home")
    assertTrue(restored.restoreFrom(store))
    assertEquals("detail", restored.current?.route)
    assertEquals("vasdk-ui", restored.current?.arguments?.get("id"))
    assertEquals("canvas", restored.current?.arguments?.get("tab"))
    assertEquals("a|b", restored.current?.arguments?.get("filter"))

    assertTrue(nav.popBackStack())
    assertEquals("home", nav.current?.route)

    nav.navigate("detail", mapOf("page" to "3"))
    assertEquals(3, nav.current?.intArg("page"))
    nav.replace("summary", mapOf("tab" to "final"))
    assertEquals("summary", nav.current?.route)
    assertEquals("final", nav.current?.arg("tab"))
    assertEquals(2, nav.state.value.entries.size)
  }

  @Test
  fun `state holder cancels child tasks on dispose and prunes completed tasks`() {
    val holder = object : VasdkStateHolder<Int, Int, String>(0) {
      val tokenIsCancelled: Boolean get() = scopeToken.isCancelled
      val trackedDisposables: Int get() = disposables.size()
      override fun dispatch(intent: Int) {
        setState { it + intent }
        launchTask(com.valdevra.vas.concurrency.VasdkImmediateDispatcher) { "done" }
        emitEffect("updated:$currentState")
      }
    }
    holder.dispatch(5)
    assertEquals(5, holder.currentState)
    assertEquals(0, holder.trackedDisposables)
    holder.dispose()
    assertTrue(holder.tokenIsCancelled)
  }

  @Test
  fun `navigation guards can block or redirect and multi-stack preserves per-tab stacks`() {
    var authenticated = false
    val guarded = VasdkNavigator("home")
    guarded.addGuard { _, target, _ ->
      if (target == "secret" && !authenticated) {
        VasdkNavGuardDecision.Redirect("login", mapOf("next" to "secret"))
      } else {
        VasdkNavGuardDecision.Allow
      }
    }
    guarded.navigate("secret")
    assertEquals("login", guarded.current?.route)
    assertEquals("secret", guarded.current?.arg("next"))

    val blocked = VasdkNavigator("home")
    blocked.addGuard { _, target, _ -> if (target == "banned") VasdkNavGuardDecision.Cancel() else VasdkNavGuardDecision.Allow }
    assertTrue(!blocked.navigate("banned"))
    assertEquals("home", blocked.current?.route)

    val multi = VasdkMultiStackNavigator("home", mapOf("home" to "feed", "profile" to "me"))
    multi.navigate("feed/42")
    assertTrue(multi.switchStack("profile"))
    multi.navigate("settings")
    assertEquals("settings", multi.currentEntry?.route)

    val store = com.valdevra.vas.runtime.VasdkStateStore()
    multi.saveTo(store)
    val restored = VasdkMultiStackNavigator("home", mapOf("home" to "feed", "profile" to "me"))
    assertTrue(restored.restoreFrom(store))
    assertEquals("profile", restored.activeStackId.value)
    assertEquals("settings", restored.currentEntry?.route)
    assertTrue(restored.popBackStack())
    assertEquals("me", restored.currentEntry?.route)
    assertTrue(restored.popBackStack()) // switches back to root stack
    assertEquals("home", restored.activeStackId.value)
    assertEquals("feed/42", restored.currentEntry?.route)
  }
}

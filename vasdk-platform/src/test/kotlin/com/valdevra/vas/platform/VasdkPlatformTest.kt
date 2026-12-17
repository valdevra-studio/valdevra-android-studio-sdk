package com.valdevra.vas.platform

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VasdkPlatformTest {

  @Test
  fun `device capabilities inspect returns valid profile`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val profile = VasdkDeviceCapabilities.inspect(context)
    assertTrue(profile.apiLevel >= 24)
    assertTrue(VasdkClipboard.copyText(context, "vasdk", "hello"))
    assertEquals("hello", VasdkClipboard.readText(context))
    assertTrue(VasdkPermissionManager.areAllGranted(context, emptyList()))
    assertTrue(!VasdkPermissionManager.areAllGranted(context, listOf(android.Manifest.permission.CAMERA)))
  }

  @Test
  fun `window insets helper inspects system bars and defaults gracefully without root insets`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val view = android.view.View(context)
    val unattached = VasdkWindowInsetsHelper.inspect(view)
    assertEquals(0, unattached.topPx)

    val built = android.view.WindowInsets.Builder()
      .setInsets(android.view.WindowInsets.Type.statusBars(), android.graphics.Insets.of(0, 48, 0, 0))
      .setInsets(android.view.WindowInsets.Type.navigationBars(), android.graphics.Insets.of(0, 0, 0, 64))
      .setInsets(android.view.WindowInsets.Type.ime(), android.graphics.Insets.of(0, 0, 0, 300))
      .build()
    val hostView = object : android.view.View(context) {
      override fun getRootWindowInsets(): android.view.WindowInsets = built
    }
    val parsed = VasdkWindowInsetsHelper.inspect(hostView)
    assertEquals(48, parsed.topPx)
    assertEquals(64, parsed.bottomPx)
    assertEquals(300, parsed.imeBottomPx)
  }
}

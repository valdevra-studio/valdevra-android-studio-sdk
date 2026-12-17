package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.studio.VasdkVerifier
import com.valdevra.vas.runtime.VasdkRuntime
import com.valdevra.vas.runtime.VasdkRuntimeState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @get:Rule
  val composeTestRule = createAndroidComposeRule<MainActivity>()

  @Test
  fun `all 14 runtime VASDK modules pass live verification suite`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val checks = VasdkVerifier.runAll(context)
    assertEquals(14, checks.size)
    assertTrue(
      "Failed checks: ${checks.filter { !it.passed }}",
      checks.all { it.passed },
    )
  }

  @Test
  fun `app initializes VasdkRuntime and exercises pro studio UI`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    assertEquals("Valdevra Android Studio SDK", context.getString(R.string.app_name))

    val runtime = VasdkRuntime.currentOrNull()
    assertNotNull(runtime)
    assertEquals(VasdkRuntimeState.RUNNING, runtime?.state)
    assertEquals(12, runtime?.registeredModules()?.size)

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("verify_all_sdk_button").assertIsDisplayed().performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("tab_native_ui").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("vasdk_native_host_view").assertIsDisplayed()
    composeTestRule.onNodeWithTag("native_preset_2").performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("tab_data_crypto").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("crypto_encrypt_button").assertIsDisplayed()

    composeTestRule.onNodeWithTag("tab_arch_net").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("network_benchmark_button").assertIsDisplayed()
  }
}

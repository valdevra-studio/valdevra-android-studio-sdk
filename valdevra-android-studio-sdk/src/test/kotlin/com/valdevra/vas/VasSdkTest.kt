package com.valdevra.vas

import org.junit.Assert.assertEquals
import org.junit.Test

class VasSdkTest {
  @Test
  fun `official identity metadata matches project specification`() {
    assertEquals("Valdevra Android Studio SDK", VasSdk.PROJECT_NAME)
    assertEquals("VAS", VasSdk.SHORT_NAME)
    assertEquals("Build Native. Build Independently. Build with Valdevra.", VasSdk.TAGLINE)
    assertEquals("valdevra-android-studio-sdk", VasSdk.GITHUB_REPOSITORY)
    assertEquals("com.valdevra", VasSdk.MAVEN_GROUP_ID)
    assertEquals("valdevra-android-studio-sdk", VasSdk.MAVEN_ARTIFACT_ID)
    assertEquals("com.valdevra.vas", VasSdk.ROOT_PACKAGE)
  }
}

package com.valdevra.vas.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class VasdkCoreJavaInteropTest {

  @Test
  public void javaCallersCanUseCorePrimitivesErgonomically() {
    VasdkConfig config = new VasdkConfig.Builder()
        .appId("com.example.javaapp")
        .environment(VasdkConfig.Environment.STAGING)
        .minLogLevel(VasdkLogLevel.WARN)
        .enableDiagnostics(true)
        .property("region", "eu")
        .build();
    assertEquals("com.example.javaapp", config.getAppId());
    assertEquals("eu", config.getProperties().get("region"));

    VasdkResult<Integer> ok = VasdkResult.success(42);
    assertTrue(ok.isSuccess());
    assertEquals(Integer.valueOf(42), ok.getOrNull());

    VasdkVersion v = VasdkVersion.parse("2.1.0");
    assertEquals(2, v.getMajor());

    VasdkServiceRegistry registry = new VasdkServiceRegistry();
    registry.register(String.class, "java-service");
    assertEquals("java-service", registry.require(String.class));
  }
}

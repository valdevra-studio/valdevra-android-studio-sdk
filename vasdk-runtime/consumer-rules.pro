# Consumer ProGuard/R8 rules for com.valdevra:vasdk-runtime
-keepattributes Signature,InnerClasses,EnclosingMethod
-keep class * implements com.valdevra.vas.runtime.VasdkModule {
  public <init>(...);
  public void onInitialize(...);
  public void onShutdown();
}

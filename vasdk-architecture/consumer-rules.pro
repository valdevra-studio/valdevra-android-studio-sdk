# Consumer ProGuard/R8 rules for com.valdevra:vasdk-architecture
-keepattributes Signature,InnerClasses,EnclosingMethod
-keepclassmembers class * extends com.valdevra.vas.architecture.VasdkStateHolder {
  public <init>(...);
}

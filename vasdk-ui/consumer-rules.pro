# Consumer ProGuard/R8 rules for com.valdevra:vasdk-ui
-keepattributes Signature,InnerClasses,EnclosingMethod
-keepclassmembers class com.valdevra.vas.ui.VasdkHostView {
  public <init>(android.content.Context);
  public <init>(android.content.Context, android.util.AttributeSet);
}

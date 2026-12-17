-keepattributes Signature,InnerClasses,EnclosingMethod
-keepclassmembers class com.valdevra.vas.compat.** { *; }
-keepclasseswithmembers class * {
  @android.webkit.JavascriptInterface <methods>;
}

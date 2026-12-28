# ProGuard rules for Kruz Android (Jetpack Compose)
-keepattributes *Annotation*
-dontwarn androidx.compose.**

-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
-keep class com.kruz.app.model.** { *; }

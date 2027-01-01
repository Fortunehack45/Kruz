# ProGuard / R8 rules for Kruz Android (Jetpack Compose)
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod
-dontwarn androidx.compose.**
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

-keep class com.kruz.app.KruzApplication { *; }
-keep class com.kruz.app.MainActivity { *; }
-keep class com.kruz.app.core.KruzRustEngine { *; }
-keep class com.kruz.app.core.** { *; }
-keep class com.kruz.app.model.** { *; }
-keep class com.kruz.app.media.KruzMediaPlaybackService { *; }
-keep class com.kruz.app.push.KruzFirebaseMessagingService { *; }
-keep class com.kruz.app.push.KruzIncomingCallService { *; }
-keep class com.kruz.app.push.KruzNotificationActionReceiver { *; }

-keepclassmembers class * extends android.app.Service { *; }
-keepclassmembers class * extends android.content.BroadcastReceiver { *; }

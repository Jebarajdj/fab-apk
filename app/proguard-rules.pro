-keep class com.fabclaimer.android.checkout.GhostWebViewEngine$AndroidBridge { *; }
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

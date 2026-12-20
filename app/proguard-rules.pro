# Preserve WebView JavascriptInterface bridge methods under R8 shrinking
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
-keepattributes JavascriptInterface
-keepclassmembers class com.example.ui.webview.AniSugeJsBridge {
    public *;
}
-keepclassmembers class com.example.data.adblock.UbolDnrParser { *; }
-keepclassmembers class com.example.data.adblock.DnrRule { *; }
-keepclassmembers class com.example.data.adblock.DnrCondition { *; }

# Suppress optional OkHttp/Conscrypt warnings on Android
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

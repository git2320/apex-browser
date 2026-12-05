# Apex Browser keeps JavaScript bridge APIs reachable for WebView pages.
-keepclassmembers class com.apexbrwser.** {
    @android.webkit.JavascriptInterface <methods>;
}

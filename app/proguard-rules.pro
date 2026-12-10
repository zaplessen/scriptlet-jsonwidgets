# Preserve JS host bridge methods for Mozilla Rhino reflection in release builds
-keepclassmembers class com.example.engine.ScriptWidgetEngine$JsHostBridge {
    public *;
}
-dontwarn org.mozilla.javascript.**

# Proguard rules for Jarvis Android App
-keep class com.antigravity.jarvis.ai.models.** { *; }
-keepclassmembers class * {
    @com.google.gson.annotations.SerializedName <fields>;
}

# Sentinel Agent ProGuard rules
-keepattributes *Annotation*
-keepattributes Signature

# Kotlinx Serialization
-keepclassmembers class kotlinx.serialization.json.** { *; }
-keep,includedescriptorclasses class com.sentinel.agent.**$$serializer { *; }
-keepclassmembers class com.sentinel.agent.** {
    *** Companion;
}
-keepclasseswithmembers class com.sentinel.agent.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**

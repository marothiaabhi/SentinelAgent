# Sentinel Agent ProGuard / R8 rules
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod

# Keep core serialized models and Android service entry points
-keep class com.sentinel.agent.core.** { *; }
-keep class com.sentinel.agent.service.** { *; }

# Kotlinx Serialization
-keepclassmembers class kotlinx.serialization.json.** { *; }
-keep,includedescriptorclasses class com.sentinel.agent.**$$serializer { *; }
-keepclassmembers class com.sentinel.agent.** {
    *** Companion;
}
-keepclasseswithmembers class com.sentinel.agent.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# OkHttp & Okio
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Security Crypto / Tink
-keep class com.google.crypto.tink.** { *; }
-dontwarn com.google.errorprone.annotations.**
-dontwarn com.google.crypto.tink.**

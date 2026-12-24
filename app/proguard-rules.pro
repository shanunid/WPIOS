# Preserve kotlinx.serialization metadata and generated serializers
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt

-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.mbios.line.data.schema.**$$serializer { *; }
-keepclassmembers class com.mbios.line.data.schema.** {
    *** Companion;
}
-keepclasseswithmembers class com.mbios.line.data.schema.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.mbios.line.data.logging.LogEntry$$serializer { *; }
-keepclassmembers class com.mbios.line.data.logging.LogEntry {
    *** Companion;
}
-keep,includedescriptorclasses class com.mbios.line.data.channel.PendingApplyMarker$$serializer { *; }

# Keep libsu shell entry points
-keep class com.topjohnwu.superuser.** { *; }
-dontwarn com.topjohnwu.superuser.**

# Keep modern libxposed API 101/102 module entry points and service provider
-keep class com.mbios.line.xposed.** { *; }
-keep class io.github.libxposed.service.** { *; }
-dontwarn io.github.libxposed.annotation.**

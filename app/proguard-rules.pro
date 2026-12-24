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

# Keep LSPosed / Vector / Xposed entry points and self-hook bridge
-keep class com.mbios.line.xposed.** { *; }
-keep class de.robv.android.xposed.** { *; }
-dontwarn de.robv.android.xposed.**

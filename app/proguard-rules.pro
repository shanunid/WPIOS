# libxposed API 102 entry point rules
-adaptresourcefilecontents META-INF/xposed/java_init.list
-keep,allowoptimization,allowobfuscation public class * extends io.github.libxposed.api.XposedModule {
    public <init>();
}

# kotlinx.serialization runtime rules (all modules with @Serializable models)
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.mbios.line.contract.**$$serializer { *; }
-keepclassmembers class com.mbios.line.contract.** {
    *** Companion;
}
-keepclasseswithmembers class com.mbios.line.contract.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.mbios.line.automation.security.**$$serializer { *; }
-keepclassmembers class com.mbios.line.automation.security.** {
    *** Companion;
}
-keepclasseswithmembers class com.mbios.line.automation.security.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.mbios.line.data.log.**$$serializer { *; }
-keepclassmembers class com.mbios.line.data.log.** {
    *** Companion;
}
-keepclasseswithmembers class com.mbios.line.data.log.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# libsu core keep rules
-keep class com.topjohnwu.superuser.** { *; }

# Note: androidx.biometric:biometric:1.4.0 bundles consumer rules fixing R8 stripping
# of FingerprintManager.AuthenticationCallback. Ed25519 library rules are intentionally
# omitted while the remote theme catalog server remains disabled/deferred.

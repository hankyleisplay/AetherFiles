# Kotlinx Serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.aether.files.model.**$$serializer { *; }
-keepclassmembers class com.aether.files.model.** {
    *** Companion;
}
-keepclasseswithmembers class com.aether.files.model.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class com.aether.files.model.** { *; }

# AndroidX DocumentFile
-keep class androidx.documentfile.** { *; }

# Keep Coil image decoders used via reflection
-dontwarn okhttp3.**
-dontwarn okio.**

# Defense-in-depth: retain AndroidViewModel (Application) constructor for default ViewModelFactory
-keepclassmembers class * extends androidx.lifecycle.AndroidViewModel {
    public <init>(android.app.Application);
}

# Kotlinx Serialization models in vault, lan, and data packages
-keep,includedescriptorclasses class com.aether.files.vault.**$$serializer { *; }
-keepclassmembers class com.aether.files.vault.** { *** Companion; }
-keepclasseswithmembers class com.aether.files.vault.** { kotlinx.serialization.KSerializer serializer(...); }
-keep class com.aether.files.vault.** { *; }

-keep,includedescriptorclasses class com.aether.files.lan.**$$serializer { *; }
-keepclassmembers class com.aether.files.lan.** { *** Companion; }
-keepclasseswithmembers class com.aether.files.lan.** { kotlinx.serialization.KSerializer serializer(...); }
-keep class com.aether.files.lan.** { *; }

-keep,includedescriptorclasses class com.aether.files.data.**$$serializer { *; }
-keepclassmembers class com.aether.files.data.** { *** Companion; }
-keepclasseswithmembers class com.aether.files.data.** { kotlinx.serialization.KSerializer serializer(...); }
-keep class com.aether.files.data.BookmarkItem { *; }
-keep class com.aether.files.data.RecentFileItem { *; }

# Shizuku UserService & AIDL interfaces
-keep class com.aether.files.privileged.ShizukuShellService { *; }
-keep class com.aether.files.privileged.IShizukuShellService** { *; }
-keep class rikka.shizuku.** { *; }
-keep class dev.rikka.shizuku.** { *; }

# Optional unused Apache Commons Compress codecs & desktop Java references
-dontwarn org.brotli.**
-dontwarn com.github.luben.zstd.**
-dontwarn org.objectweb.asm.**
-dontwarn javax.naming.**
-dontwarn org.apache.commons.codec.**
-dontwarn java.awt.**

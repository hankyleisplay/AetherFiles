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

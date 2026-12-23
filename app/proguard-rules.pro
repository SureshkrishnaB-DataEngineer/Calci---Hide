# VaultShield ProGuard / R8 keep rules

# SQLCipher JNI & native bindings
-keep class net.zetetic.** { *; }
-keep class net.zetetic.database.sqlcipher.** { *; }
-dontwarn net.zetetic.**

# Google Tink cryptography & protobuf lite
-keepclassmembers class * extends com.google.crypto.tink.shaded.protobuf.GeneratedMessageLite {
    <fields>;
}
-keep class com.google.crypto.tink.** { *; }
-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.annotation.**

# Room entities & database schemas
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }

# Kotlinx Serialization (for .pvault manifest)
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class io.github.sureshkrishnab.vaultshield.data.backup.**$$serializer { *; }
-keepclassmembers class io.github.sureshkrishnab.vaultshield.data.backup.** {
    *** Companion;
}

# Media3 ExoPlayer
-keep class androidx.media3.exoplayer.** { *; }
-keep class androidx.media3.datasource.** { *; }
-dontwarn androidx.media3.**

# CameraX
-keep class androidx.camera.core.** { *; }
-keep class androidx.camera.camera2.** { *; }

# Coil 3
-keep class coil3.** { *; }
-dontwarn coil3.**

# Shizuku binder IPC & UserService
-keep class rikka.shizuku.** { *; }
-keep class moe.shizuku.** { *; }
-dontwarn rikka.shizuku.**
-dontwarn moe.shizuku.**
-keep class io.github.sureshkrishnab.vaultshield.apphide.IAppHideService { *; }
-keep class io.github.sureshkrishnab.vaultshield.apphide.IAppHideService$** { *; }
-keep class io.github.sureshkrishnab.vaultshield.apphide.ShizukuAppHideUserService { *; }

# Ext4Silicon ProGuard rules for Compose Multiplatform Desktop Release DMG

-dontobfuscate
-dontwarn kotlin.annotations.**
-dontwarn org.slf4j.**
-dontwarn io.ktor.**
-dontwarn kotlinx.coroutines.**
-dontwarn kotlinx.serialization.**
-dontwarn org.jetbrains.skia.**
-dontwarn org.jetbrains.skiko.**
-dontwarn androidx.compose.**
-dontwarn com.jetbrains.**

# Keep main entry point
-keepclasseswithmembers public class io.github.andres04.ext4silicon.MainKt {
    public static void main(java.lang.String[]);
}

# Keep kotlinx.serialization generated serializers and Companion objects
-keepattributes *Annotation*, InnerClasses, Signature, EnclosingMethod
-keep,includedescriptorclasses class io.github.andres04.ext4silicon.**$$serializer { *; }
-keepclassmembers class io.github.andres04.ext4silicon.** {
    *** Companion;
}
-keepclasseswithmembers class io.github.andres04.ext4silicon.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class kotlinx.serialization.** { *; }

# Keep Ktor CIO engine and ServiceLoader providers
-keep class io.ktor.client.engine.cio.** { *; }
-keep class * implements io.ktor.client.HttpClientEngineContainer { *; }
-keep class * implements kotlinx.coroutines.internal.MainDispatcherFactory { *; }
-keep class * implements kotlinx.coroutines.CoroutineExceptionHandler { *; }

# Keep Koin DI definitions
-keep class org.koin.** { *; }

# Keep Compose / Skiko JNI bridges
-keep class org.jetbrains.skia.** { *; }
-keep class org.jetbrains.skiko.** { *; }
-keep class androidx.compose.ui.platform.** { *; }

# ---------------------------------------------------------------------------
# Sade TV — R8 rules.
# Most libraries below ship consumer rules inside their AARs/JARs; the rules
# here cover reflection paths those defaults do not, plus warnings for
# optional platform classes that are never present on Android.
# ---------------------------------------------------------------------------

# Keep line numbers for readable crash traces, hide original file names.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

# ---------------------------- Media3 / ExoPlayer ---------------------------
# Extension renderers and decoders are loaded reflectively by
# DefaultRenderersFactory / DefaultExtractorsFactory when present.
-keepclassmembers class androidx.media3.decoder.** { <init>(...); }
-keepclassmembers class * extends androidx.media3.exoplayer.Renderer { <init>(...); }
-dontwarn androidx.media3.decoder.**
-dontwarn org.checkerframework.**
-dontwarn kotlin.annotations.jvm.**
-dontwarn javax.annotation.**

# --------------------------------- OkHttp ----------------------------------
# Optional TLS providers that OkHttp probes for at runtime.
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# -------------------------- Kotlinx Serialization --------------------------
-keepattributes RuntimeVisibleAnnotations,AnnotationDefault
-if @kotlinx.serialization.Serializable class **
-keepclassmembers class <1> {
    static <1>$Companion Companion;
}
-if @kotlinx.serialization.Serializable class ** {
    static **$* *;
}
-keepclassmembers class <2>$<3> {
    kotlinx.serialization.KSerializer serializer(...);
}
-if @kotlinx.serialization.Serializable class ** {
    public static ** INSTANCE;
}
-keepclassmembers class <1> {
    public static <1> INSTANCE;
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.orderafk.sadetv.**$$serializer { *; }
-keepclassmembers class com.orderafk.sadetv.** {
    *** Companion;
}
-keepclasseswithmembers class com.orderafk.sadetv.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-dontnote kotlinx.serialization.**

# ---------------------------------- Room -----------------------------------
# Generated *_Impl classes are instantiated reflectively by Room.databaseBuilder.
-keep class * extends androidx.room.RoomDatabase { <init>(); }
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface *
-dontwarn androidx.room.paging.**

# ---------------------------------- Coil -----------------------------------
# Coil 3 discovers network fetchers via ServiceLoader.
-keep class * implements coil3.util.FetcherServiceLoaderTarget { <init>(); }
-keep class * implements coil3.util.DecoderServiceLoaderTarget { <init>(); }

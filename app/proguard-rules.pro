# ---------------------------------------------------------------------------
# Release is minified/shrunk (see app/build.gradle.kts). These rules keep the
# reflective / generated entry points that R8 cannot infer on its own.
# ---------------------------------------------------------------------------

# Keep annotation metadata for Room, kotlinx.serialization and Compose runtime.
-keepattributes *Annotation*, Signature, EnclosingMethod, InnerClasses, Exceptions, SourceFile, LineNumberTable
-keepattributes RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations, AnnotationDefault

# ---- kotlinx.serialization ----
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class com.tuanji.bookkeeping.**$$serializer { *; }
-keepclassmembers class com.tuanji.bookkeeping.** { *** Companion; }
-keepclasseswithmembers class com.tuanji.bookkeeping.** { kotlinx.serialization.KSerializer serializer(...); }
# @Serializable data classes / @SerialName fields are reached reflectively.
-keepclasseswithmembers class * { @kotlinx.serialization.Serializable <init>(...); }
-keepclassmembers class * { @kotlinx.serialization.SerialName <fields>; }
# Serialization plugin may generate companion-based serializers for model classes.
-keep class com.tuanji.bookkeeping.data.model.** { *; }

# ---- Room ----
# Generated implementations (*_Impl) are instantiated reflectively by Room.
-keep class * extends androidx.room.RoomDatabase { <init>(); }
-keep class **_Impl { *; }
-keep @androidx.room.Entity class * { *; }
-keepclassmembers class * {
    @androidx.room.PrimaryKey <fields>;
    @androidx.room.ColumnInfo <fields>;
    @androidx.room.Relation <fields>;
    @androidx.room.Embedded <fields>;
}
-dontwarn androidx.room.paging.**

# ---- SQLCipher ----
# JNI/native entry points must keep their exact names and signatures.
-keepclasseswithmembernames class * { native <methods>; }
-keep class net.sqlcipher.** { *; }
-dontwarn net.sqlcipher.**

# ---- Sherpa-ONNX (offline voice plugin runtime) ----
-keep class com.k2fsa.sherpa.onnx.** { *; }
-dontwarn com.k2fsa.sherpa.onnx.**
-dontwarn com.bihe0832.**

# ---- Compose ----
# Composable singletons and lambdas are looked up by the runtime; library-owned
# rules cover most of this, these are the app-side reflective entry points.
-keep class **.ComposableSingletons$* { *; }
-keepclassmembers class ** { @androidx.compose.runtime.Composable <methods>; }
-dontwarn androidx.compose.**

# ---- Enums / Android components (reflection-based serialization) ----
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
-keep class * implements android.os.Parcelable { public static final android.os.Parcelable$Creator *; }
-keep class com.tuanji.bookkeeping.MainActivity { *; }

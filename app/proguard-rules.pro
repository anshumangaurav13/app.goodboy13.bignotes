# BigNotes R8 / ProGuard Rules

# Native Rust JNI bridge (libbignotes_core.so)
-keep class app.goodboy13.bignotes.core.geometry.NativeStrokeTessellator {
    native <methods>;
}
-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}

# Room database & generated implementations
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }
-dontwarn androidx.room.paging.**

# Google ML Kit Digital Ink Recognition (JNI & reflective model loading)
-keep class com.google.mlkit.vision.digitalink.** { *; }
-keep class com.google.mlkit.common.** { *; }
-keep class com.google.android.gms.internal.mlkit_vision_digital_ink.** { *; }
-dontwarn com.google.android.gms.**
-dontwarn com.google.mlkit.**

# Preserve line numbers and file names for readable release crash stack traces
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

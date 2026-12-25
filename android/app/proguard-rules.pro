-keep class org.tensorflow.lite.** { *; }
-keep class com.google.ai.edge.litert.** { *; }
-dontwarn org.tensorflow.lite.**
-dontwarn com.google.ai.edge.litert.**
# Media3 guards newer Android classes by version. Merging its classes undoes that, and exporting a film crashed on Android 10.
-keep,allowshrinking,allowobfuscation class androidx.media3.** { *; }
-dontwarn androidx.media3.**

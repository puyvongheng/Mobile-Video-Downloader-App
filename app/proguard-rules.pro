# Keep Chaquopy Python bridge classes & callbacks
-keep class com.chaquo.python.** { *; }
-keep interface com.koy.videodownloader.engine.PythonDownloadCallback { *; }
-keepclassmembers class * implements com.koy.videodownloader.engine.PythonDownloadCallback {
    public *;
}

# Keep Kotlinx Serialization models
-keepattributes *Annotation*, InnerClasses
-keepclassmembers class kotlinx.serialization.json.** { *; }
-keepclassmembers class com.koy.videodownloader.domain.model.** { *; }

# Keep FFmpegKit classes
-keep class com.arthenica.ffmpegkit.** { *; }

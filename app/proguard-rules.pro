# Rust resolves this class by JNI symbol and looks up callback methods by name.
-keep class dev.nekodl.NativeEngine { *; }
-keep interface dev.nekodl.TransferSink { *; }
-keep class * implements dev.nekodl.TransferSink { *; }

# Preserve the Python bridge and the two Android reflection entry points.
-keep class com.chaquo.python.** { *; }
-keep class dev.nekodl.DownloadModel { public <init>(android.app.Application); }
-keep class dev.nekodl.Library { *; }
-keep class dev.nekodl.Library_Impl { *; }

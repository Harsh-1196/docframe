# DocFrame ProGuard / R8 rules

# Keep Room entities and DAOs intact (Room generates implementations, extra safety for schema reflection)
-keep class com.docframe.gallery.data.local.db.** { *; }

# Keep WorkManager worker constructors invoked via reflection
-keep class com.docframe.gallery.worker.** extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}

# Keep Coil 3 custom components safe from aggressive stripping
-keep class com.docframe.gallery.data.image.** { *; }

# Preserve source file & line numbers for crash diagnostics
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

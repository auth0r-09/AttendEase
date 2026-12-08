# Keep Room database, DAOs, and Entities
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-keep @androidx.room.Dao class *
-dontwarn androidx.room.paging.**

# Keep WorkManager Workers & BroadcastReceivers instantiated via reflection
-keep class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-keep class * extends android.content.BroadcastReceiver
-keep class * extends android.appwidget.AppWidgetProvider

# Keep AttendEase data models, receivers, workers, and widget
-keep class com.foss.attendease.data.** { *; }
-keep class com.foss.attendease.utils.** { *; }
-keep class com.foss.attendease.widget.** { *; }

# Keep Kotlin Coroutines & Serialization metadata
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}


# --- AttendEase Release Hardening (Android 15/16 + R8) ---
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
-keep class com.foss.attendease.** { *; }
-keepclassmembers enum com.foss.attendease.** { *; }
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao class * { *; }
-keep class androidx.biometric.** { *; }
-keep class androidx.fragment.app.** { *; }
-keep class kotlinx.coroutines.** { *; }
-dontwarn kotlinx.coroutines.**
-dontwarn androidx.work.**

# Keep SQLCipher & AndroidX SQLite bindings
-keep class net.sqlcipher.** { *; }
-keep class androidx.sqlite.** { *; }
-dontwarn net.sqlcipher.**

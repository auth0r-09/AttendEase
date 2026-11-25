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

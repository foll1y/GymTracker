# Room entities, DAOs, database & models
-keep class com.example.gymtracker.data.local.** { *; }
-keep class com.example.gymtracker.data.model.** { *; }
-keep class * extends androidx.room.RoomDatabase { *; }
-dontwarn androidx.room.paging.**

# Services & WorkManager
-keep class com.example.gymtracker.service.RestTimerService { *; }
-keep class com.example.gymtracker.service.WorkoutReminderWorker { *; }
-keep class * extends androidx.work.CoroutineWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}

# Health Connect
-keep class androidx.health.connect.** { *; }
-dontwarn androidx.health.connect.**
-keep class androidx.health.platform.** { *; }
-dontwarn androidx.health.platform.**

# Compose 1.6 + Lifecycle 2.8 LocalLifecycleOwner reflective bridge
-keep class androidx.compose.ui.platform.AndroidCompositionLocals_androidKt { *; }

# Kotlin coroutines / serialization noise
-dontwarn java.lang.instrument.ClassFileTransformer
-dontwarn sun.misc.SignalHandler

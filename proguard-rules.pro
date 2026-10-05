# SubsTrack ProGuard Rules

# Keep data classes used with Gson reflection
-keep class com.substrack.data.Subscription { *; }
-keep class com.substrack.data.ReminderConfig { *; }
-keep class com.substrack.data.ReminderPhaseDef { *; }
-keep class com.substrack.data.NotificationHistory { *; }
-keep class com.substrack.data.NotificationHistoryDao { *; }
-keep class com.substrack.data.SubscriptionDao { *; }
-keep class com.substrack.data.SubscriptionDatabase { *; }

# Keep all data model classes
-keep class com.substrack.data.** { *; }

# Gson specific rules
-keepattributes *Annotation*
-keepattributes SourceFile,LineNumberTable
-keep public class com.google.gson.** { *; }
-keep class com.google.gson.stream.** { *; }

# Room
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *

# Kotlin coroutines
-keepattributes *Annotation*, InnerClasses
-dontwarn kotlin.**
-dontwarn kotlinx.coroutines.internal.**
-keepclassmembers class kotlinx.coroutines.** {
    volatile <fields>;
}
-keepclasseswithmembers class kotlinx.coroutines.** {
    volatile <fields>;
}

# WorkManager
-keep class androidx.work.impl.** { *; }
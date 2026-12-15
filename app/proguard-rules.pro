# SubsTrack ProGuard Rules
-keepclassmembers class com.substrack.data.** {
    *;
}
-keep class androidx.room.** { *; }

# Gson reflection targets — keep field names for JSON serialization.
# NOTE: MoneyDto is nested inside Money's companion object, so its binary
# name is com.substrack.data.Money$Companion$MoneyDto (covered by Money$*
# and listed explicitly). BackupFile is a TOP-LEVEL class in the data
# package (not nested in BackupManager).
-keep class com.substrack.data.Money { *; }
-keepclassmembers class com.substrack.data.Money { *; }
-keepclassmembers class com.substrack.data.Money$* { *; }
-keepclassmembers class com.substrack.data.Money$Companion$MoneyDto { *; }
-keep class com.substrack.data.BackupFile { *; }
-keepclassmembers class com.substrack.data.BackupFile { *; }
-keep class com.substrack.data.ExchangeRatePreference { *; }
-keepclassmembers class com.substrack.data.ExchangeRatePreference { *; }

# Keep Room entities and DAOs intact
-keep class com.sonder.app.data.local.** { *; }

# SQLCipher: native database implementation + Room's SupportSQLiteOpenHelper.
-keep class net.zetetic.database.** { *; }
-dontwarn net.zetetic.database.**
-keep class androidx.sqlite.db.** { *; }

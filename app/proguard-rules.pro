# Keep Room entities and DAOs intact
-keep class com.sonder.app.data.local.** { *; }

# ONNX Runtime: JNI bridges and session classes are reached by native code.
-keep class ai.onnxruntime.** { *; }
-dontwarn ai.onnxruntime.**

# SQLCipher: native database implementation + Room's SupportSQLiteOpenHelper.
-keep class net.zetetic.database.** { *; }
-dontwarn net.zetetic.database.**
-keep class androidx.sqlite.db.** { *; }

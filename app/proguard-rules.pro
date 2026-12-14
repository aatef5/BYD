# JNA discovers native bindings and structure fields through reflection.
-keep class com.sun.jna.** { *; }
-keep class org.vosk.** { *; }
# Preserve value objects used by spoken-command regression tests in the minified app.
-keep class com.bydassistantng.offline.OfflineCommands** { *; }
-keep class androidx.tracing.** { *; }
# Release instrumentation shares these libraries with the app. Preserve their public
# runtime entry points rather than excluding them from the test APK after R8 removes them.
-keep class kotlin.** { *; }
-keep class kotlinx.coroutines.** { *; }
-keep class dagger.hilt.android.EntryPointAccessors { *; }
# JNA also ships desktop-only AWT helpers; Android never calls those helpers.
-dontwarn java.awt.**

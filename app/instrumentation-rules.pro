# Test runners discover tests reflectively. Keep the regression entry point intact.
-keep class com.bydassistantng.offline.OfflineRuntimeTest { *; }
# Desktop-only helpers and compile-time annotations are not Android runtime code.
-dontwarn java.awt.**
-dontwarn javax.lang.model.**

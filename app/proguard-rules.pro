# JNA discovers native bindings and structure fields through reflection.
-keep class com.sun.jna.** { *; }
-keep class org.vosk.** { *; }
-keep class com.bydassistantng.offline.LocalLlm { *; }
# JNA also ships desktop-only AWT helpers; Android never calls those helpers.
-dontwarn java.awt.**

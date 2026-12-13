# Consumer ProGuard rules for :player module
-keep class com.xtsream.player.** { *; }
-keep class is.xyz.mpv.** { *; }
-keepclassmembers class is.xyz.mpv.MPVLib {
    public static void eventProperty(...);
    public static void event(int);
    public static void logMessage(java.lang.String, int, java.lang.String);
}

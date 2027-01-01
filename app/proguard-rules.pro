# Enum class
-keepclassmembers,allowoptimization enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

-keep,allowoptimization class * extends androidx.preference.PreferenceFragmentCompat
-keepclassmembers class org.frknkrc44.hma_oss.databinding.**  {
    public <methods>;
}


# Keep native Chiribana provider entrypoints for app_process.
-keep class org.frknkrc44.hma_oss.api.** { *; }
-keep class org.chiribana.api.native.** { *; }

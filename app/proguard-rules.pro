# JNI entry points are resolved by name from Kotlin; nothing to keep beyond defaults.
-keepclasseswithmembernames class * {
    native <methods>;
}
-keep class com.fabiangs.mpvworkstation.playback.MpvNative { *; }

# Keep QuarkBox data & UI classes intact
-keep class com.quarkbox.app.** { *; }

# Media3 / ExoPlayer + Jellyfin FFmpeg software audio decoder
-keep class androidx.media3.** { *; }
-keep class androidx.media3.decoder.ffmpeg.** { *; }
-dontwarn androidx.media3.**

# OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Coil
-dontwarn coil.**

# ZXing
-dontwarn com.google.zxing.**

# SLF4J (transitive from junrar; falls back to NOP logger when no binder is packaged)
-dontwarn org.slf4j.impl.StaticLoggerBinder

# SMBJ (Apache-2.0) + MBassador reflective handlers + ASN.1
-keep class com.hierynomus.smbj.** { *; }
-keep class com.hierynomus.asn1.** { *; }
-keep class com.hierynomus.security.** { *; }
-keep class net.engio.mbassy.** { *; }
-keepclassmembers class * {
    @net.engio.mbassy.listener.Handler *;
}
-dontwarn javax.el.**
-dontwarn org.ietf.jgss.**

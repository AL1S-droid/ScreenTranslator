# 默认不混淆（release 关闭 minify）。若开启混淆，需保留以下规则：

# ML Kit / Google Play Services
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.** { *; }

# OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**
-keep class okhttp3.** { *; }
-keep class okio.** { *; }

# Kotlin 协程
-dontwarn kotlinx.coroutines.**

# ---- kotlinx.serialization ----
# 三家的 DTO 都靠 @Serializable 生成 serializer，R8 不能把它优化掉
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**

-keepclassmembers class dev.campushub.** {
    *** Companion;
}
-keepclasseswithmembers class dev.campushub.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class dev.campushub.**$$serializer { *; }

# @Serializable 标注的类的构造器与字段
-keepclassmembers @kotlinx.serialization.Serializable class dev.campushub.** {
    *** Companion;
    *** INSTANCE;
    kotlinx.serialization.KSerializer serializer(...);
}

# ---- OkHttp ----
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# ---- ML Kit ----
-keep class com.google.mlkit.** { *; }
-dontwarn com.google.mlkit.**

# ---- 保留行号，崩溃栈才有意义 ----
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# ---- 不要打印任何 token 相关日志 ----
-assumenosideeffects class android.util.Log {
    public static *** d(...);
    public static *** v(...);
}

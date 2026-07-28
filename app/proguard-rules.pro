# 皮卡鱼引擎 JNI 不混淆
-keep class com.sojourners.xiangqi.engine.bridge.EngineBridge { *; }

# Room 实体不混淆
-keep class com.sojourners.xiangqi.data.local.entity.** { *; }

# ONNX Runtime
-keep class ai.onnxruntime.** { *; }

# 7-Zip-JBinding（JNI库，R8混淆后JNI方法名对不上会崩溃）
-keep class net.sf.sevenzipjbinding.** { *; }
-dontwarn net.sf.sevenzipjbinding.**

# OkHttp（WebView下载用）
-dontwarn okhttp3.**
-dontwarn okio.**

# 应用自身（R8混淆导致Compose状态/data class比较失败、反射调用崩溃等）
-keep class com.sojourners.xiangqi.** { *; }
-keepclassmembers class com.sojourners.xiangqi.** { *; }

# Compose Theme 相关类（防止 R8 移除）
-keep class com.sojourners.xiangqi.ui.theme.** { *; }
-keep class * extends androidx.compose.runtime.Composer { *; }

# Compose 相关（防止 R8 移除 Compose 生成的类）
-keep class androidx.compose.** { *; }
-keep class * extends androidx.compose.** { *; }

# Hilt
-keep class dagger.hilt.** { *; }
-keep class javax.inject.** { *; }

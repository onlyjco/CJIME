# App ProGuard rules
-dontobfuscate

-optimizations !class/merging/*

# Keep utility classes used by Application and services
-keep class com.kingzcheung.xime.util.** { *; }

# luaj 插件运行时: 库注册依赖反射（bind 通过 getConstructor/getMethod 按名查找实现类），
# R8 无法静态发现 Bit32LibV 等实现类，整体保留不裁剪
-keep class org.luaj.vm2.** { *; }

# luaj 可选依赖（Android 上不存在）：JSR-223 script / bcel 后端 / JDK 内部类
-dontwarn javax.script.**
-dontwarn org.apache.bcel.**
-dontwarn com.sun.nio.file.**
-dontwarn kotlin.Cloneable$DefaultImpls

# Keep Kotlin stdlib classes used by plugins via parent classloader
# Plugins use compileOnly(plugin-core), so Kotlin stdlib resolves from host app.
# R8 strips unused stdlib methods — these rules ensure plugins can call them.
-keep class kotlin.Metadata { *; }

-keep class com.kingzcheung.xime.plugin.** { *; }
-keepclassmembers class com.kingzcheung.xime.plugin.** { *; }

-keep class com.kingzcheung.xime.rime.** { *; }
-keep class com.kingzcheung.xime.**Jni** { *; }

-keepattributes SourceFile,LineNumberTable

-dontwarn java.lang.management.ManagementFactory
-dontwarn java.lang.management.RuntimeMXBean

-processkotlinnullchecks remove
# Kotlin configuration fields are read by sherpa-onnx JNI.
-keep class com.k2fsa.sherpa.onnx.** { *; }

# OCR native bindings construct these classes and access their members by name.
-keep class ai.onnxruntime.** { *; }
-keep class org.opencv.** { *; }
# 九键主体 T9KeyboardContent 和它的 lambda 钉住，不让 R8 往里内联、不改参数表（防止正式包寄存器超 256 导致闪退）。
-keepclassmembers,allowobfuscation,allowshrinking class com.kingzcheung.xime.ui.keyboard.T9KeyboardLayoutKt {
    *** T9KeyboardContent*(...);
}
# 主字母键盘 KeyboardLayout 及其 lambda 同样钉住，防止 R8 跨类合并或过度内联使寄存器超 256 引发参数错乱闪退。
-keepclassmembers,allowobfuscation,allowshrinking class com.kingzcheung.xime.ui.keyboard.KeyboardLayoutKt {
    *** KeyboardLayout*(...);
}
# 核心按键组件 SwipeableKeyButton 钉住，防止 R8 过度内联使其突破 DEX 256 寄存器上限。
-keepclassmembers,allowobfuscation,allowshrinking class com.kingzcheung.xime.ui.keyboard.KeyButtonKt {
    *** SwipeableKeyButton*(...);
}

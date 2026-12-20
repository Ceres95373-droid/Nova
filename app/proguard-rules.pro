# Keep libbox / gomobile generated classes and native bindings.
-keep class io.nekohasekai.libbox.** { *; }
-keep class go.** { *; }
-keepclasseswithmembernames class * { native <methods>; }

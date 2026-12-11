# Xposed 由框架按类名反射加载，入口不能混淆/裁掉
-keep class com.chuzhihang.ksubeta.XposedInit { *; }
-keep class com.chuzhihang.ksubeta.hook.** { *; }
-keep class com.chuzhihang.ksubeta.core.** { *; }
-keepclassmembers class * implements android.app.Application$ActivityLifecycleCallbacks { *; }
-dontwarn de.robv.android.xposed.**

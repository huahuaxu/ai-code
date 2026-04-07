# 胖包专用：在优化阶段裁掉 assert 相关分支（配合 -assumenosideeffects java.lang.AssertionError）
# 不混淆、不收缩（避免 Gson / JSqlParser 被误删）

-dontobfuscate
-dontshrink
-optimizationpasses 5
-allowaccessmodification

-keep public class com.thlsql.Main {
    public static void main(java.lang.String[]);
}
-keep class com.thlsql.** { *; }
-keep class com.google.gson.** { *; }
-keep class net.sf.jsqlparser.** { *; }

-assumenosideeffects class java.lang.AssertionError {
    <init>(...);
}

-dontwarn
-ignorewarnings

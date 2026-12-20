# Keep stack traces and class/method names readable in wrapper_log.txt and crash diagnosis.
-dontobfuscate
-keepattributes SourceFile,LineNumberTable,Exceptions,InnerClasses,EnclosingMethod,Signature

# Host reflection entrypoints (CopperComponentFactory / Wrapper.kt)
-keep public class copper.wrapper.Wrapper {
    public static void build(java.lang.String[]);
    public static void launch(java.lang.String[]);
    public static android.app.Activity instantiateActivity();
}

# Superclass injected by DexPatcher beneath the game's Activity
-keep public class copper.wrapper.WrapperActivity {
    public <init>();
    protected void attachBaseContext(android.content.Context);
    public java.io.File getFilesDir();
    public java.io.File getExternalFilesDir(java.lang.String);
    public java.io.File[] getExternalFilesDirs(java.lang.String);
    public java.io.File getCacheDir();
    public java.io.File getCodeCacheDir();
}

# Runtime state & version metadata
-keep public class copper.wrapper.Vars {
    public static *;
}

-keep public class copper.wrapper.WrapperVersion {
    public static *;
    public *;
}

-keep public class copper.wrapper.apk.ApkInfo {
    public *;
}

# Optional / compile-only references inside Guava and smali-dexlib2
-dontwarn javax.annotation.**
-dontwarn org.checkerframework.**
-dontwarn com.google.errorprone.**
-dontwarn com.google.j2objc.**
-dontwarn com.google.common.**
-dontwarn com.android.tools.smali.**
-dontwarn sun.misc.Unsafe
-dontwarn java.lang.invoke.**
-dontwarn java.lang.management.**

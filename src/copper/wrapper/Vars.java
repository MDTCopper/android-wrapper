package copper.wrapper;

import copper.wrapper.apk.ApkInfo;
import java.io.File;

/** Runtime state populated by {@link Wrapper#launch(String[])} (modeled after Mindustry/loader {@code Vars}). */
public final class Vars {
    public static volatile File gameApk;
    public static volatile File gameDataDir;
    public static volatile File cacheDir;
    public static volatile ApkInfo apkInfo;
    public static volatile ClassLoader gameClassLoader;
    public static volatile Class<?> gameActivityClass;

    private Vars() {}
}

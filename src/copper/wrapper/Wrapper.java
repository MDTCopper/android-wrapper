package copper.wrapper;

import android.app.Activity;
import android.os.Build;
import copper.wrapper.apk.ApkInfo;
import copper.wrapper.apk.ApkManifest;
import copper.wrapper.apk.NativeLibs;
import copper.wrapper.cache.CacheMeta;
import copper.wrapper.cache.WrapperCache;
import copper.wrapper.patch.DexPatcher;
import copper.wrapper.util.ArgParser;
import copper.wrapper.util.FilesUtil;
import copper.wrapper.util.Log;
import dalvik.system.DelegateLastClassLoader;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.util.Arrays;
import java.util.Objects;

/**
 * Thin two-phase entry facade for {@code android-wrapper}:
 * {@link #build(String[])} prepares the minimal overlay DEX and native cache off the main thread;
 * {@link #launch(String[])} and {@link #instantiateActivity()} boot from cache inside the game process
 * using native {@link DelegateLastClassLoader} over {@code patch.jar:game.apk}.
 */
public final class Wrapper {
    private Wrapper() {}

    public static void build(String[] args) {
        File[] apkHolder = {null};
        File[] cacheHolder = {null};
        boolean[] debugHolder = {false};

        ArgParser parser = new ArgParser();
        parser.option("G", "apk", p -> apkHolder[0] = new File(p));
        parser.option("C", "cache", p -> cacheHolder[0] = new File(p));
        parser.flag("d", "debug", () -> debugHolder[0] = true);
        parser.parse(args);

        File apk = requireFile(apkHolder[0], "-G / --apk");
        File cacheRoot = requireArg(cacheHolder[0], "-C / --cache");
        cacheRoot.mkdirs();
        Log.setDebug(debugHolder[0]);

        try {
            Log.info("android-wrapper " + WrapperVersion.CURRENT + " build (apk=" + apk.getName()
                    + ", abis=" + Arrays.toString(NativeLibs.supportedAbis()) + ")");

            String nativePath = NativeLibs.prepare(apk, cacheRoot);
            WrapperCache cache = new WrapperCache(cacheRoot);
            WrapperCache.Entry entry = cache.resolve(apk);

            if (entry.isReady() && Objects.equals(entry.meta.nativeSearchPath, nativePath)) {
                ensureRuntimeApkReadOnly(apk, entry);
                Log.info("Cache up to date: " + entry.key);
                return;
            }

            String launcherClass = ApkManifest.findLauncherActivity(apk);
            Log.info("Manifest launcher activity: " + launcherClass);

            String baseClass = DexPatcher.patch(apk, launcherClass, entry.patchDexJar);
            ensureRuntimeApkReadOnly(apk, entry);
            cache.save(entry, new CacheMeta(launcherClass, baseClass, nativePath));
            Log.info("Build ready: key=" + entry.key + ", launcher=" + launcherClass + ", base=" + baseClass);
        } catch (Throwable e) {
            Log.error("Wrapper build failed", e);
            rethrow(e);
        }
    }

    public static void launch(String[] args) {
        File[] apkHolder = {null};
        File[] dataHolder = {null};
        File[] cacheHolder = {null};
        boolean[] debugHolder = {false};

        ArgParser parser = new ArgParser();
        parser.option("G", "apk", p -> apkHolder[0] = new File(p));
        parser.option("D", "data", p -> dataHolder[0] = new File(p));
        parser.option("C", "cache", p -> cacheHolder[0] = new File(p));
        parser.flag("d", "debug", () -> debugHolder[0] = true);
        parser.parse(args);

        File apk = requireFile(apkHolder[0], "-G / --apk");
        File dataDir = requireArg(dataHolder[0], "-D / --data");
        File cacheRoot = requireArg(cacheHolder[0], "-C / --cache");

        dataDir.mkdirs();
        cacheRoot.mkdirs();
        Log.setDebug(debugHolder[0]);
        Log.setOutputFile(new File(dataDir, "wrapper_log.txt"));

        Vars.gameApk = apk;
        Vars.gameDataDir = dataDir;
        Vars.cacheDir = cacheRoot;

        try {
            Log.info("android-wrapper " + WrapperVersion.CURRENT
                    + " launch (apk=" + apk.getName() + ", api=" + Build.VERSION.SDK_INT + ")");

            WrapperCache cache = new WrapperCache(cacheRoot);
            WrapperCache.Entry entry = cache.resolve(apk);
            if (!entry.isReady())
                throw new IllegalStateException("Runtime cache does not exist; call Wrapper.build first");

            String nativePath = NativeLibs.verifyOrPrepare(apk, cacheRoot, entry.meta.nativeSearchPath);
            Log.debug("nativeSearchPath=" + nativePath);

            File runtimeApk = ensureRuntimeApkReadOnly(apk, entry);
            String dexPath = entry.patchDexJar.getAbsolutePath()
                    + File.pathSeparator + runtimeApk.getAbsolutePath();
            ClassLoader cl = new DelegateLastClassLoader(dexPath, nativePath, Wrapper.class.getClassLoader());
            Vars.gameClassLoader = cl;

            Class<?> activityClass = Class.forName(entry.meta.launcherClass, false, cl);
            if (!WrapperActivity.class.isAssignableFrom(activityClass)) {
                throw new IllegalStateException(
                        entry.meta.launcherClass + " does not extend copper.wrapper.WrapperActivity");
            }
            Vars.gameActivityClass = activityClass;
            Log.info("activity=" + activityClass.getName() + " (base=" + entry.meta.patchedBaseClass + ")");

            Vars.apkInfo = ApkInfo.probe(runtimeApk);
            if (Vars.apkInfo == null || Vars.apkInfo.usesMigrationMarkers)
                writeMigrationMarkers(dataDir);
        } catch (Throwable e) {
            Log.error("Wrapper launch failed", e);
            rethrow(e);
        }
    }

    public static Activity instantiateActivity() {
        Class<?> target = Vars.gameActivityClass;
        if (target == null)
            throw new IllegalStateException("Wrapper not launched; call Wrapper.launch first");
        try {
            Constructor<?> ctor = target.getDeclaredConstructor();
            ctor.setAccessible(true);
            return (Activity) ctor.newInstance();
        } catch (RuntimeException e) {
            throw e;
        } catch (Throwable e) {
            throw new RuntimeException("Failed to instantiate " + target.getName(), e);
        }
    }

    /**
     * Android 14+ requires every file in {@link DelegateLastClassLoader}'s dexPath to be read-only.
     * Uses {@code apk} directly when it is already (or can be marked) read-only; falls back
     * to a read-only copy inside internal cache only if {@code apk} sits on writable FUSE storage.
     */
    private static File ensureRuntimeApkReadOnly(File apk, WrapperCache.Entry entry) throws IOException {
        if (!apk.canWrite() || apk.setReadOnly())
            return apk;
        Log.info("APK is on writable storage; staging read-only copy in cache");
        FilesUtil.copyReadOnly(apk, entry.cachedApk);
        return entry.cachedApk;
    }

    private static void writeMigrationMarkers(File dir) throws IOException {
        FilesUtil.writeIfAbsent(new File(dir, "files_moved"), "files moved");
        FilesUtil.writeIfAbsent(new File(dir, "files_moved_103"), "files moved again");
    }

    private static File requireArg(File file, String flag) {
        if (file == null)
            throw new IllegalArgumentException("Missing " + flag + " <path>");
        return file;
    }

    private static File requireFile(File file, String flag) {
        requireArg(file, flag);
        if (!file.isFile())
            throw new IllegalArgumentException("File not found for " + flag + ": " + file.getAbsolutePath());
        return file;
    }

    private static void rethrow(Throwable e) {
        if (e instanceof RuntimeException)
            throw (RuntimeException) e;
        throw new RuntimeException(e);
    }
}

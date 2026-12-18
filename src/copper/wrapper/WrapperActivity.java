package copper.wrapper;

import android.app.*;
import android.content.*;
import android.content.res.loader.*;
import android.os.*;
import copper.wrapper.util.Log;
import java.io.*;

/**
 * Replacement base {@link Activity} injected beneath the game's direct {@code android.app.Activity}
 * subclass (same principle as {@code LoaderActivity} in {@code MDTCopper/loader}).
 */
public class WrapperActivity extends Activity {
    public WrapperActivity() {
        if (Vars.gameDataDir == null || Vars.cacheDir == null || Vars.gameApk == null)
            throw new IllegalStateException("WrapperActivity created before Wrapper.launch");
    }

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(newBase);

        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            Log.error("Uncaught exception on " + thread.getName(), error);
            finishAndRemoveTask();
        });

        try {
            ParcelFileDescriptor pfd = ParcelFileDescriptor.open(
                    Vars.gameApk, ParcelFileDescriptor.MODE_READ_ONLY);
            ResourcesProvider provider = ResourcesProvider.loadFromApk(pfd);
            ResourcesLoader loader = new ResourcesLoader();
            loader.addProvider(provider);
            getResources().addLoaders(loader);
        } catch (Throwable e) {
            throw new RuntimeException("Failed to inject assets from " + Vars.gameApk, e);
        }
    }

    @Override
    public File getFilesDir() {
        Vars.gameDataDir.mkdirs();
        return Vars.gameDataDir;
    }

    @Override
    public File getExternalFilesDir(String type) {
        Vars.gameDataDir.mkdirs();
        return Vars.gameDataDir;
    }

    @Override
    public File[] getExternalFilesDirs(String type) {
        return new File[]{getExternalFilesDir(type)};
    }

    /**
     * Kept in internal {@code cacheDir} rather than {@code gameDataDir}: on Android 14+,
     * vanilla Mindustry copies Java mod jars into {@code getCacheDir()/mods} and calls
     * {@code setReadOnly()}, which fails on FUSE external storage.
     */
    @Override
    public File getCacheDir() {
        File dir = new File(Vars.cacheDir, "game-cache");
        dir.mkdirs();
        return dir;
    }

    @Override
    public File getCodeCacheDir() {
        File dir = new File(Vars.cacheDir, "code-cache");
        dir.mkdirs();
        return dir;
    }
}

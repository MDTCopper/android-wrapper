package copper.wrapper.cache;

import copper.wrapper.patch.DexPatcher;
import copper.wrapper.util.FilesUtil;
import java.io.*;
import java.util.*;
import java.util.zip.*;

/**
 * Manages the on-disk build cache layout (modeled after {@code MDTCopper/loader}'s {@code DexCache}):
 * {@code <cacheRoot>/patched/<apk-key>/{patch.jar, meta.properties}}.
 */
public final class WrapperCache {
    private static final String FORMAT_VERSION = "v3";

    private final File patchedRoot;

    public WrapperCache(File cacheRoot) {
        this.patchedRoot = new File(cacheRoot, "patched");
    }

    public static final class Entry {
        public final String key;
        public final File dir;
        public final File patchDexJar;
        public final File cachedApk;
        public final File metaFile;
        public final CacheMeta meta;

        Entry(String key, File dir, File patchDexJar, File cachedApk, File metaFile, CacheMeta meta) {
            this.key = key;
            this.dir = dir;
            this.patchDexJar = patchDexJar;
            this.cachedApk = cachedApk;
            this.metaFile = metaFile;
            this.meta = meta;
        }

        public boolean isReady() {
            return meta != null && patchDexJar.isFile() && patchDexJar.length() > 0;
        }
    }

    public Entry resolve(File apk) throws IOException {
        String key = computeApkKey(apk);
        File dir = new File(patchedRoot, key);
        File dexJar = new File(dir, "patch.jar");
        File cachedApk = new File(dir, "game.apk");
        File metaFile = new File(dir, "meta.properties");
        CacheMeta meta = (dexJar.isFile() && dexJar.length() > 0) ? CacheMeta.read(metaFile) : null;
        if (meta != null)
            FilesUtil.ensureReadOnly(dexJar);
        return new Entry(key, dir, dexJar, cachedApk, metaFile, meta);
    }

    public Entry save(Entry entry, CacheMeta meta) throws IOException {
        FilesUtil.ensureReadOnly(entry.patchDexJar);
        meta.write(entry.metaFile);
        return new Entry(entry.key, entry.dir, entry.patchDexJar, entry.cachedApk, entry.metaFile, meta);
    }

    public static String computeApkKey(File apk) throws IOException {
        try (ZipFile zip = new ZipFile(apk)) {
            List<ZipEntry> dexEntries = DexPatcher.collectDexEntries(zip);
            if (dexEntries.isEmpty())
                throw new IllegalArgumentException("No classes*.dex entries found in " + apk.getName());
            ZipEntry manifest = zip.getEntry("AndroidManifest.xml");
            StringBuilder sb = new StringBuilder(FORMAT_VERSION);
            if (manifest != null)
                sb.append("|M:").append(manifest.getSize()).append(':').append(manifest.getCrc());
            for (ZipEntry e : dexEntries)
                sb.append('|').append(e.getName()).append(':').append(e.getSize()).append(':').append(e.getCrc());
            return FilesUtil.sha256Short(sb.toString());
        }
    }
}

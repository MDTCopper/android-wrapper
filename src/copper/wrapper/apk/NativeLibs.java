package copper.wrapper.apk;

import android.os.Build;
import copper.wrapper.util.FilesUtil;
import java.io.*;
import java.util.*;
import java.util.zip.*;

/**
 * Resolves W^X-safe native libraries ({@code lib/<abi>/*.so}) directly from an APK:
 * uses zero-extraction {@code apk!/lib/<abi>} when all entries are {@code STORED},
 * otherwise extracts atomically into a content-addressed directory under {@code <cache>/native/}
 * with {@code 0500} (executable, read-only) permissions.
 */
public final class NativeLibs {
    private NativeLibs() {}

    public static String[] supportedAbis() {
        return (Build.SUPPORTED_ABIS != null && Build.SUPPORTED_ABIS.length > 0)
                ? Build.SUPPORTED_ABIS
                : new String[]{"arm64-v8a", "armeabi-v7a"};
    }

    public static String prepare(File apk, File cacheRoot) throws IOException {
        return prepare(apk, cacheRoot, supportedAbis());
    }

    public static String prepare(File apk, File cacheRoot, String[] abis) throws IOException {
        try (ZipFile zip = new ZipFile(apk)) {
            for (String abi : abis) {
                String libPrefix = "lib/" + abi + "/";
                List<ZipEntry> entries = new ArrayList<>();
                boolean allStored = true;

                Enumeration<? extends ZipEntry> en = zip.entries();
                while (en.hasMoreElements()) {
                    ZipEntry e = en.nextElement();
                    if (e.isDirectory())
                        continue;
                    String name = e.getName();
                    if (name.startsWith(libPrefix) && name.endsWith(".so")) {
                        entries.add(e);
                        if (e.getMethod() != ZipEntry.STORED)
                            allStored = false;
                    }
                }
                if (entries.isEmpty())
                    continue;

                if (allStored)
                    return apk.getAbsolutePath() + "!/lib/" + abi;

                entries.sort(Comparator.comparing(ZipEntry::getName));
                String key = fingerprint(entries);
                File stagingDir = new File(new File(new File(cacheRoot, "native"), key), abi);
                stagingDir.mkdirs();

                for (ZipEntry e : entries) {
                    String soName = e.getName().substring(e.getName().lastIndexOf('/') + 1);
                    File dst = new File(stagingDir, soName);
                    if (!dst.isFile() || dst.length() != e.getSize()) {
                        File tmp = new File(stagingDir, soName + ".tmp");
                        try (InputStream in = zip.getInputStream(e); OutputStream out = new FileOutputStream(tmp)) {
                            byte[] buf = new byte[16384];
                            int n;
                            while ((n = in.read(buf)) >= 0) {
                                if (n > 0) out.write(buf, 0, n);
                            }
                        }
                        tmp.setExecutable(true, true);
                        FilesUtil.moveReplace(tmp, dst);
                    }
                    dst.setExecutable(true, true);
                    dst.setReadOnly();
                }
                return stagingDir.getAbsolutePath();
            }
        }
        return null;
    }

    /** Verifies a previously prepared native path, re-extracting if the OS evicted the cache dir. */
    public static String verifyOrPrepare(File apk, File cacheRoot, String cachedPath) throws IOException {
        if (cachedPath == null)
            return null;
        if (cachedPath.contains("!/lib/"))
            return cachedPath;
        File dir = new File(cachedPath);
        if (dir.isDirectory()) {
            File[] sos = dir.listFiles((d, name) -> name.endsWith(".so"));
            if (sos != null && sos.length > 0) {
                for (File so : sos) {
                    so.setExecutable(true, true);
                    so.setReadOnly();
                }
                return cachedPath;
            }
        }
        return prepare(apk, cacheRoot);
    }

    private static String fingerprint(List<ZipEntry> entries) {
        StringBuilder sb = new StringBuilder();
        for (ZipEntry e : entries)
            sb.append(e.getName()).append(':').append(e.getSize()).append(':').append(e.getCrc()).append('|');
        return FilesUtil.sha256Short(sb.toString());
    }
}

package copper.wrapper.cache;

import copper.wrapper.util.FilesUtil;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Properties;

/** Metadata persisted alongside a built {@code patched.jar} in {@link WrapperCache}. */
public final class CacheMeta {
    public final String launcherClass;
    public final String patchedBaseClass;
    public final String nativeSearchPath;

    public CacheMeta(String launcherClass, String patchedBaseClass, String nativeSearchPath) {
        this.launcherClass = launcherClass;
        this.patchedBaseClass = patchedBaseClass;
        this.nativeSearchPath = nativeSearchPath;
    }

    public static CacheMeta read(File file) throws IOException {
        if (!file.isFile())
            return null;
        Properties props = new Properties();
        try (InputStream in = new FileInputStream(file)) {
            props.load(new InputStreamReader(in, StandardCharsets.UTF_8));
        }
        String launcher = props.getProperty("launcherClass");
        String base = props.getProperty("patchedBaseClass");
        String nativePath = props.getProperty("nativeSearchPath");
        if (launcher == null || launcher.isEmpty() || base == null || base.isEmpty())
            return null;
        return new CacheMeta(launcher, base,
                (nativePath != null && !nativePath.isEmpty()) ? nativePath : null);
    }

    public void write(File file) throws IOException {
        Properties props = new Properties();
        props.setProperty("launcherClass", launcherClass);
        props.setProperty("patchedBaseClass", patchedBaseClass);
        if (nativeSearchPath != null)
            props.setProperty("nativeSearchPath", nativeSearchPath);

        File parent = file.getParentFile();
        if (parent != null)
            parent.mkdirs();
        File tmp = new File(parent, file.getName() + ".tmp");
        try (Writer w = new OutputStreamWriter(new FileOutputStream(tmp), StandardCharsets.UTF_8)) {
            props.store(w, "android-wrapper build cache");
        }
        FilesUtil.moveReplace(tmp, file);
    }
}

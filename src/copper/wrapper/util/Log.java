package copper.wrapper.util;

import java.io.*;
import java.nio.charset.StandardCharsets;

/**
 * Decoupled logger mirroring to Android logcat and a dedicated wrapper log file
 * ({@code wrapper_log.txt}) so game startup never overwrites wrapper diagnostics.
 */
public final class Log {
    private static final String TAG = "AndroidWrapper";

    private static volatile boolean debug;
    private static PrintWriter fileWriter;

    private Log() {}

    public static void setDebug(boolean enabled) {
        debug = enabled;
    }

    public static boolean isDebug() {
        return debug;
    }

    public static void setOutputFile(File file) {
        try {
            if (fileWriter != null)
                fileWriter.close();
            File parent = file.getParentFile();
            if (parent != null)
                parent.mkdirs();
            fileWriter = new PrintWriter(new OutputStreamWriter(
                    new FileOutputStream(file, false), StandardCharsets.UTF_8), true);
        } catch (IOException ignored) {
            fileWriter = null;
        }
    }

    public static void debug(String msg) {
        if (!debug)
            return;
        android.util.Log.d(TAG, msg);
        if (fileWriter != null)
            fileWriter.println("[D] " + msg);
    }

    public static void info(String msg) {
        android.util.Log.i(TAG, msg);
        if (fileWriter != null)
            fileWriter.println("[I] " + msg);
    }

    public static void warn(String msg) {
        android.util.Log.w(TAG, msg);
        if (fileWriter != null)
            fileWriter.println("[W] " + msg);
    }

    public static void error(String msg, Throwable error) {
        android.util.Log.e(TAG, msg, error);
        if (fileWriter != null) {
            fileWriter.println("[E] " + msg);
            if (error != null)
                error.printStackTrace(fileWriter);
        }
    }
}

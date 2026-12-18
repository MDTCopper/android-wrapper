package copper.wrapper.apk;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;

/**
 * Optional version metadata probed from {@code assets/version.properties} inside the APK
 * for storage migration markers and diagnostic logging.
 */
public final class ApkInfo {
    public final String version;
    public final int number;
    public final int build;
    public final boolean bleedingEdge;
    public final boolean usesMigrationMarkers;

    private ApkInfo(String version, int number, int build, boolean bleedingEdge) {
        this.version = version;
        this.number = number;
        this.build = build;
        this.bleedingEdge = bleedingEdge;

        boolean isLibGdx = !bleedingEdge && ((build > 0 && build <= 64) || (build == 0 && number >= 1 && number <= 4));
        this.usesMigrationMarkers = !isLibGdx;
    }

    public static ApkInfo probe(File apk) {
        if (apk == null || !apk.isFile())
            return null;
        try (ZipFile zip = new ZipFile(apk)) {
            ZipEntry e = zip.getEntry("assets/version.properties");
            if (e == null)
                e = zip.getEntry("version.properties");
            if (e == null)
                return null;
            try (InputStream in = zip.getInputStream(e)) {
                Properties props = new Properties();
                props.load(new InputStreamReader(in, StandardCharsets.UTF_8));
                String type = props.getProperty("type", "unknown").trim();
                int num = parseLeadingInt(props.getProperty("number"));
                String rawBuild = props.getProperty("build", "0").trim();
                int bld = parseLeadingInt(rawBuild);
                boolean be = "bleeding-edge".equalsIgnoreCase(type) || "be".equalsIgnoreCase(type);
                String label = num > 0 ? (num + "-" + type + "-" + rawBuild) : (type + "-" + rawBuild);
                return new ApkInfo(label, num, bld, be);
            }
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static int parseLeadingInt(String s) {
        if (s == null)
            return 0;
        int n = 0;
        boolean any = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '0' && c <= '9') {
                n = n * 10 + (c - '0');
                any = true;
            } else if (any) {
                break;
            }
        }
        return any ? n : 0;
    }

    @Override
    public String toString() {
        return version;
    }
}

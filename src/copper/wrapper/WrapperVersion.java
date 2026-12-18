package copper.wrapper;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Properties;

/**
 * Wrapper's own version metadata loaded from {@code /wrapper.properties} (generated at build time
 * by Gradle's {@code writeVersion} task, following {@code MDTCopper/loader}'s {@code LoaderVersion}).
 */
public final class WrapperVersion {
    public static final WrapperVersion CURRENT = load();

    public final String version;
    public final boolean snapshot;
    public final String commit;
    public final boolean custom;

    private WrapperVersion(String version, boolean snapshot, String commit, boolean custom) {
        this.version = version;
        this.snapshot = snapshot;
        this.commit = commit;
        this.custom = custom;
    }

    public static WrapperVersion load() {
        Properties props = new Properties();
        try (InputStream in = WrapperVersion.class.getResourceAsStream("/wrapper.properties")) {
            if (in == null)
                return new WrapperVersion("0.0.0", true, "", true);
            props.load(new InputStreamReader(in, StandardCharsets.UTF_8));
        } catch (IOException e) {
            return new WrapperVersion("0.0.0", true, "", true);
        }
        String ver = props.getProperty("version", "0.0.0").trim();
        boolean snap = Boolean.parseBoolean(props.getProperty("snapshot", "false"));
        String sha = props.getProperty("commit", "").trim();
        boolean cust = Boolean.parseBoolean(props.getProperty("custom", "false"));
        return new WrapperVersion(ver, snap, sha, cust);
    }

    /**
     * Human-readable build label: {@code v0.1.0} for a release, {@code snapshot+a1b2c3d} for a
     * commit-stamped snapshot, or {@code snapshot+custom} for local/modified builds.
     */
    public String label() {
        if (!snapshot)
            return "v" + version;
        if (custom)
            return "snapshot+custom";
        return commit.isEmpty() ? "snapshot" : "snapshot+" + commit;
    }

    @Override
    public String toString() {
        return label();
    }
}

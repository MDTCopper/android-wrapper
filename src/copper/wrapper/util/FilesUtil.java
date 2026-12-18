package copper.wrapper.util;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.zip.*;

/** Shared file, stream, hashing, and permission helpers. */
public final class FilesUtil {
    private static final char[] HEX = "0123456789abcdef".toCharArray();

    private FilesUtil() {}

    public static byte[] readAllBytes(ZipFile zip, ZipEntry entry) throws IOException {
        try (InputStream in = zip.getInputStream(entry)) {
            int expected = entry.getSize() > 0 && entry.getSize() < Integer.MAX_VALUE
                    ? (int) entry.getSize() : 16384;
            ByteArrayOutputStream out = new ByteArrayOutputStream(expected);
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) >= 0) {
                if (n > 0) out.write(buf, 0, n);
            }
            return out.toByteArray();
        }
    }

    public static void writeStoredEntry(ZipOutputStream zos, String name, byte[] data) throws IOException {
        ZipEntry out = new ZipEntry(name);
        out.setMethod(ZipEntry.STORED);
        out.setSize(data.length);
        out.setCompressedSize(data.length);
        CRC32 crc = new CRC32();
        crc.update(data);
        out.setCrc(crc.getValue());
        zos.putNextEntry(out);
        zos.write(data);
        zos.closeEntry();
    }

    public static void copyReadOnly(File src, File dst) throws IOException {
        if (dst.isFile() && dst.length() == src.length() && !dst.canWrite())
            return;
        File parent = dst.getParentFile();
        if (parent != null)
            parent.mkdirs();
        File tmp = new File(parent, dst.getName() + ".tmp");
        try (InputStream in = new BufferedInputStream(new FileInputStream(src));
             OutputStream out = new BufferedOutputStream(new FileOutputStream(tmp))) {
            byte[] buf = new byte[32768];
            int n;
            while ((n = in.read(buf)) >= 0) {
                if (n > 0) out.write(buf, 0, n);
            }
        } catch (Throwable e) {
            tmp.delete();
            if (e instanceof IOException)
                throw (IOException) e;
            throw new IOException("Failed to copy " + src + " to " + dst, e);
        }
        tmp.setReadOnly();
        moveReplace(tmp, dst);
        ensureReadOnly(dst);
    }

    public static void moveReplace(File src, File dst) throws IOException {
        Files.move(src.toPath(), dst.toPath(), StandardCopyOption.REPLACE_EXISTING);
    }

    public static void ensureReadOnly(File file) {
        if (file.canWrite() && !file.setReadOnly())
            Log.warn("Failed to mark read-only (Android 14+ may reject it): " + file);
    }

    public static void writeIfAbsent(File file, String content) throws IOException {
        if (file.exists())
            return;
        File parent = file.getParentFile();
        if (parent != null)
            parent.mkdirs();
        try (FileOutputStream fos = new FileOutputStream(file)) {
            fos.write(content.getBytes(StandardCharsets.UTF_8));
        }
    }

    public static String sha256Short(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(input.getBytes(StandardCharsets.UTF_8));
            char[] out = new char[16];
            for (int i = 0; i < 8; i++) {
                int v = digest[i] & 0xFF;
                out[i * 2] = HEX[v >>> 4];
                out[i * 2 + 1] = HEX[v & 0x0F];
            }
            return new String(out);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}

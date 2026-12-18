package copper.wrapper.apk;

import copper.wrapper.util.FilesUtil;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.zip.*;

/**
 * Pure-Java parser for binary {@code AndroidManifest.xml} (AXML) inside an APK.
 * Resolves the fully qualified class name of the {@code MAIN/LAUNCHER} activity
 * (including {@code <activity-alias android:targetActivity="..."/>}).
 */
public final class ApkManifest {
    private static final int RES_STRING_POOL_TYPE = 0x0001;
    private static final int RES_XML_TYPE = 0x0003;
    private static final int RES_XML_START_ELEMENT_TYPE = 0x0102;
    private static final int RES_XML_END_ELEMENT_TYPE = 0x0103;
    private static final int RES_XML_RESOURCE_MAP_TYPE = 0x0180;

    private static final int UTF8_FLAG = 0x00000100;
    private static final int TYPE_STRING = 0x03;

    private static final int ATTR_NAME_RES_ID = 0x01010003;
    private static final int ATTR_TARGET_ACTIVITY_RES_ID = 0x01010402;

    private static final String ACTION_MAIN = "android.intent.action.MAIN";
    private static final String CATEGORY_LAUNCHER = "android.intent.category.LAUNCHER";

    private ApkManifest() {}

    public static String findLauncherActivity(File apk) throws IOException {
        try (ZipFile zip = new ZipFile(apk)) {
            ZipEntry entry = zip.getEntry("AndroidManifest.xml");
            if (entry == null)
                throw new IllegalArgumentException("AndroidManifest.xml not found in " + apk.getName());
            String launcher = parseLauncherActivity(FilesUtil.readAllBytes(zip, entry));
            if (launcher == null || launcher.isEmpty())
                throw new IllegalStateException("No MAIN/LAUNCHER activity declared in " + apk.getName());
            return launcher;
        }
    }

    public static String parseLauncherActivity(byte[] data) {
        if (data.length < 8)
            throw new IllegalArgumentException("Truncated AndroidManifest.xml");
        ByteBuffer buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        int fileType = buf.getShort(0) & 0xFFFF;
        if (fileType != RES_XML_TYPE)
            throw new IllegalArgumentException("Invalid binary XML magic: 0x" + Integer.toHexString(fileType));

        String[] strings = null;
        int[] resIds = new int[0];

        String pkg = null;
        String currentComponent = null;
        String currentActivityName = null;
        String currentTargetActivity = null;
        boolean inIntentFilter = false;
        boolean hasMain = false;
        boolean hasLauncher = false;

        int pos = buf.getShort(2) & 0xFFFF;
        int limit = Math.min(data.length, buf.getInt(4));

        while (pos + 8 <= limit) {
            int chunkType = buf.getShort(pos) & 0xFFFF;
            int headerSize = buf.getShort(pos + 2) & 0xFFFF;
            int chunkSize = buf.getInt(pos + 4);
            if (chunkSize < 8 || pos + chunkSize > limit)
                break;

            if (chunkType == RES_STRING_POOL_TYPE) {
                strings = parseStringPool(buf, pos, chunkSize);
            } else if (chunkType == RES_XML_RESOURCE_MAP_TYPE) {
                int count = (chunkSize - headerSize) / 4;
                resIds = new int[count];
                for (int i = 0; i < count; i++)
                    resIds[i] = buf.getInt(pos + headerSize + i * 4);
            } else if (chunkType == RES_XML_START_ELEMENT_TYPE && strings != null) {
                int nameIdx = buf.getInt(pos + 20);
                String tag = str(strings, nameIdx);
                int attrStart = buf.getShort(pos + 24) & 0xFFFF;
                int attrSize = buf.getShort(pos + 26) & 0xFFFF;
                int attrCount = buf.getShort(pos + 28) & 0xFFFF;
                int attrsBase = pos + headerSize + attrStart;

                if ("manifest".equals(tag)) {
                    String p = readAttr(buf, strings, resIds, attrsBase, attrSize, attrCount, "package", 0);
                    if (p != null) pkg = p;
                } else if ("activity".equals(tag) || "activity-alias".equals(tag)) {
                    currentComponent = tag;
                    currentActivityName = readAttr(buf, strings, resIds, attrsBase, attrSize, attrCount, "name", ATTR_NAME_RES_ID);
                    currentTargetActivity = "activity-alias".equals(tag)
                            ? readAttr(buf, strings, resIds, attrsBase, attrSize, attrCount, "targetActivity", ATTR_TARGET_ACTIVITY_RES_ID)
                            : null;
                } else if ("intent-filter".equals(tag) && currentComponent != null) {
                    inIntentFilter = true;
                    hasMain = false;
                    hasLauncher = false;
                } else if (inIntentFilter && "action".equals(tag)) {
                    String val = readAttr(buf, strings, resIds, attrsBase, attrSize, attrCount, "name", ATTR_NAME_RES_ID);
                    if (ACTION_MAIN.equals(val)) hasMain = true;
                } else if (inIntentFilter && "category".equals(tag)) {
                    String val = readAttr(buf, strings, resIds, attrsBase, attrSize, attrCount, "name", ATTR_NAME_RES_ID);
                    if (CATEGORY_LAUNCHER.equals(val)) hasLauncher = true;
                }
            } else if (chunkType == RES_XML_END_ELEMENT_TYPE && strings != null) {
                int nameIdx = buf.getInt(pos + 20);
                String tag = str(strings, nameIdx);
                if ("intent-filter".equals(tag) && inIntentFilter) {
                    if (hasMain && hasLauncher) {
                        String rawName = "activity-alias".equals(currentComponent)
                                ? currentTargetActivity
                                : currentActivityName;
                        if (rawName != null && !rawName.isEmpty())
                            return resolveClassName(pkg, rawName);
                    }
                    inIntentFilter = false;
                    hasMain = false;
                    hasLauncher = false;
                } else if (("activity".equals(tag) || "activity-alias".equals(tag))
                        && tag.equals(currentComponent)) {
                    currentComponent = null;
                    currentActivityName = null;
                    currentTargetActivity = null;
                    inIntentFilter = false;
                }
            }

            pos += chunkSize;
        }
        return null;
    }

    private static String readAttr(
            ByteBuffer buf, String[] strings, int[] resIds,
            int base, int attrSize, int attrCount, String targetName, int targetResId) {
        if (attrSize < 20)
            return null;
        for (int i = 0; i < attrCount; i++) {
            int off = base + i * attrSize;
            int nameIdx = buf.getInt(off + 4);
            boolean matched = (targetResId != 0 && nameIdx >= 0 && nameIdx < resIds.length && resIds[nameIdx] == targetResId)
                    || targetName.equals(str(strings, nameIdx));
            if (!matched)
                continue;
            int rawValueIdx = buf.getInt(off + 8);
            if (rawValueIdx >= 0)
                return str(strings, rawValueIdx);
            int dataType = buf.get(off + 15) & 0xFF;
            int data = buf.getInt(off + 16);
            if (dataType == TYPE_STRING)
                return str(strings, data);
            return null;
        }
        return null;
    }

    private static String[] parseStringPool(ByteBuffer buf, int chunkStart, int chunkSize) {
        int stringCount = buf.getInt(chunkStart + 8);
        int flags = buf.getInt(chunkStart + 16);
        int stringsStart = buf.getInt(chunkStart + 20);
        boolean utf8 = (flags & UTF8_FLAG) != 0;
        int offsetsBase = chunkStart + 28;
        int dataBase = chunkStart + stringsStart;
        int chunkEnd = chunkStart + chunkSize;

        String[] result = new String[stringCount];
        for (int i = 0; i < stringCount; i++) {
            int strOff = dataBase + buf.getInt(offsetsBase + i * 4);
            if (strOff < dataBase || strOff >= chunkEnd)
                continue;
            result[i] = utf8 ? readUtf8String(buf, strOff, chunkEnd) : readUtf16String(buf, strOff, chunkEnd);
        }
        return result;
    }

    private static String readUtf8String(ByteBuffer buf, int off, int limit) {
        int pos = off;
        int b = buf.get(pos++) & 0xFF;
        if ((b & 0x80) != 0) pos++;
        int byteLen = buf.get(pos++) & 0xFF;
        if ((byteLen & 0x80) != 0)
            byteLen = ((byteLen & 0x7F) << 8) | (buf.get(pos++) & 0xFF);
        int end = Math.min(pos + byteLen, limit);
        byte[] bytes = new byte[end - pos];
        for (int i = 0; i < bytes.length; i++)
            bytes[i] = buf.get(pos + i);
        return new String(bytes, StandardCharsets.UTF_8);
    }

    private static String readUtf16String(ByteBuffer buf, int off, int limit) {
        int pos = off;
        int charLen = buf.getShort(pos) & 0xFFFF;
        pos += 2;
        if ((charLen & 0x8000) != 0) {
            charLen = ((charLen & 0x7FFF) << 16) | (buf.getShort(pos) & 0xFFFF);
            pos += 2;
        }
        int maxChars = Math.min(charLen, (limit - pos) / 2);
        char[] chars = new char[maxChars];
        for (int i = 0; i < maxChars; i++)
            chars[i] = buf.getChar(pos + i * 2);
        return new String(chars);
    }

    private static String resolveClassName(String pkg, String name) {
        if (name.startsWith("."))
            return pkg != null ? pkg + name : name;
        if (name.indexOf('.') < 0)
            return pkg != null ? pkg + "." + name : name;
        return name;
    }

    private static String str(String[] pool, int idx) {
        return (idx >= 0 && idx < pool.length) ? pool[idx] : null;
    }
}

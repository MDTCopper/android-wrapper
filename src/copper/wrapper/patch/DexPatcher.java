package copper.wrapper.patch;

import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.iface.DexFile;
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c;
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction3rc;
import com.android.tools.smali.dexlib2.iface.reference.MethodReference;
import com.android.tools.smali.dexlib2.iface.reference.Reference;
import com.android.tools.smali.dexlib2.immutable.ImmutableDexFile;
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction35c;
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction3rc;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import com.android.tools.smali.dexlib2.rewriter.ClassDefRewriter;
import com.android.tools.smali.dexlib2.rewriter.DexRewriter;
import com.android.tools.smali.dexlib2.rewriter.Rewriter;
import com.android.tools.smali.dexlib2.rewriter.RewriterModule;
import com.android.tools.smali.dexlib2.rewriter.Rewriters;
import com.android.tools.smali.dexlib2.writer.io.MemoryDataStore;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import copper.wrapper.util.FilesUtil;
import copper.wrapper.util.Log;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;

/**
 * Minimal overlay DEX patcher: traces the launcher activity's inheritance chain up to the direct
 * {@code android.app.Activity} subclass, rewrites that base class's superclass and any
 * {@code invoke-direct}/{@code invoke-super} calls to {@code android.app.Activity} along the chain
 * to target {@code copper.wrapper.WrapperActivity}, and writes a tiny {@code STORED} read-only
 * overlay jar (~20–30 KB) to {@code outputJar}.
 *
 * <p>The original APK's DEX files remain untouched and are loaded behind the overlay by
 * {@link dalvik.system.PathClassLoader}, preserving R8 layout and avoiding full-DEX rewrites.
 */
public final class DexPatcher {
    private DexPatcher() {}

    /**
     * Generates a minimal overlay DEX jar at {@code outputJar} and returns the fully qualified
     * name of the direct {@code Activity} base class that was patched.
     */
    public static String patch(File apk, String launcherClass, File outputJar) throws IOException {
        try (ZipFile zip = new ZipFile(apk)) {
            List<ZipEntry> dexEntries = collectDexEntries(zip);
            if (dexEntries.isEmpty())
                throw new IllegalArgumentException("No classes*.dex entries found in " + apk.getName());

            int count = dexEntries.size();
            Opcodes[] dexOpcodes = new Opcodes[count];
            DexBackedDexFile[] parsedDex = new DexBackedDexFile[count];
            Map<String, String> superMap = new HashMap<>(4096);
            Map<String, Integer> ownerDex = new HashMap<>(4096);

            for (int i = 0; i < count; i++) {
                byte[] raw = FilesUtil.readAllBytes(zip, dexEntries.get(i));
                dexOpcodes[i] = opcodesFor(raw);
                parsedDex[i] = new DexBackedDexFile(dexOpcodes[i], raw);
                for (ClassDef cls : parsedDex[i].getClasses()) {
                    String type = cls.getType();
                    superMap.put(type, cls.getSuperclass());
                    ownerDex.put(type, i);
                }
            }

            List<String> chain = ActivityTracer.traceActivityChain(launcherClass, superMap);
            String targetDesc = chain.get(chain.size() - 1);
            int targetDexIdx = ownerDex.get(targetDesc);
            boolean needsRewrite = ActivityTracer.ACTIVITY_TYPE.equals(superMap.get(targetDesc));
            String baseClassName = ActivityTracer.fromDescriptor(targetDesc);
            Log.info("Resolved Activity chain (" + chain.size() + " classes), base=" + baseClassName
                    + (needsRewrite ? " (emitting overlay)" : " (already extends WrapperActivity)"));

            List<ClassDef> chainClasses = new ArrayList<>(chain.size());
            for (String desc : chain) {
                int dexIdx = ownerDex.get(desc);
                chainClasses.add(findClassDef(parsedDex[dexIdx], desc));
            }

            byte[] overlayDex = buildOverlayDex(dexOpcodes[targetDexIdx], chainClasses, targetDesc, needsRewrite);

            File parent = outputJar.getParentFile();
            if (parent != null)
                parent.mkdirs();
            File tmp = new File(parent, outputJar.getName() + ".tmp");

            try (ZipOutputStream zos = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(tmp)))) {
                FilesUtil.writeStoredEntry(zos, "classes.dex", overlayDex);
            } catch (Throwable e) {
                tmp.delete();
                if (e instanceof IOException)
                    throw (IOException) e;
                throw new IOException("Failed to write overlay DEX for " + apk.getName(), e);
            }

            tmp.setReadOnly();
            FilesUtil.moveReplace(tmp, outputJar);
            FilesUtil.ensureReadOnly(outputJar);
            Log.info("Wrote overlay DEX jar: " + outputJar.length() + " B (" + chain.size() + " classes)");
            return baseClassName;
        }
    }

    public static List<ZipEntry> collectDexEntries(ZipFile zip) {
        List<ZipEntry> entries = new ArrayList<>();
        Enumeration<? extends ZipEntry> en = zip.entries();
        while (en.hasMoreElements()) {
            ZipEntry e = en.nextElement();
            if (e.isDirectory())
                continue;
            String name = e.getName();
            if (name.startsWith("classes") && name.endsWith(".dex") && name.indexOf('/') < 0)
                entries.add(e);
        }
        entries.sort(Comparator.comparing(ZipEntry::getName));
        return entries;
    }

    private static ClassDef findClassDef(DexBackedDexFile dex, String desc) {
        for (ClassDef cls : dex.getClasses()) {
            if (desc.equals(cls.getType()))
                return cls;
        }
        throw new IllegalStateException("Target class not found in DEX: " + desc);
    }

    private static byte[] buildOverlayDex(
            Opcodes opcodes, List<ClassDef> chainClasses, String targetDesc, boolean needsRewrite)
            throws IOException {
        List<ClassDef> outClasses = new ArrayList<>(chainClasses.size());
        if (needsRewrite) {
            DexRewriter rewriter = new DexRewriter(new RewriterModule() {
                @Override
                public Rewriter<ClassDef> getClassDefRewriter(Rewriters rewriters) {
                    return new ClassDefRewriter(rewriters) {
                        @Override
                        public ClassDef rewrite(ClassDef classDef) {
                            if (!targetDesc.equals(classDef.getType()))
                                return super.rewrite(classDef);
                            return new RewrittenClassDef(classDef) {
                                @Override
                                public String getSuperclass() {
                                    return ActivityTracer.WRAPPER_ACTIVITY_TYPE;
                                }
                            };
                        }
                    };
                }

                @Override
                public Rewriter<Instruction> getInstructionRewriter(Rewriters rewriters) {
                    return DexPatcher::rewriteSuperInvoke;
                }
            });
            Rewriter<ClassDef> classRewriter = rewriter.getClassDefRewriter();
            for (ClassDef cls : chainClasses)
                outClasses.add(classRewriter.rewrite(cls));
        } else {
            outClasses.addAll(chainClasses);
        }

        DexFile overlay = new ImmutableDexFile(opcodes, outClasses);
        MemoryDataStore store = new MemoryDataStore();
        DexPool.writeTo(store, overlay);
        return store.getData();
    }

    private static Instruction rewriteSuperInvoke(Instruction insn) {
        switch (insn.getOpcode()) {
            case INVOKE_DIRECT:
            case INVOKE_SUPER: {
                Instruction35c i = (Instruction35c) insn;
                MethodReference ref = redirectActivityMethod(i.getReference());
                if (ref == null)
                    return insn;
                return new ImmutableInstruction35c(
                        i.getOpcode(), i.getRegisterCount(),
                        i.getRegisterC(), i.getRegisterD(), i.getRegisterE(),
                        i.getRegisterF(), i.getRegisterG(), ref);
            }
            case INVOKE_DIRECT_RANGE:
            case INVOKE_SUPER_RANGE: {
                Instruction3rc i = (Instruction3rc) insn;
                MethodReference ref = redirectActivityMethod(i.getReference());
                if (ref == null)
                    return insn;
                return new ImmutableInstruction3rc(
                        i.getOpcode(), i.getStartRegister(), i.getRegisterCount(), ref);
            }
            default:
                return insn;
        }
    }

    private static MethodReference redirectActivityMethod(Reference ref) {
        if (!(ref instanceof MethodReference))
            return null;
        MethodReference mr = (MethodReference) ref;
        if (!ActivityTracer.ACTIVITY_TYPE.equals(mr.getDefiningClass()))
            return null;
        return new ImmutableMethodReference(
                ActivityTracer.WRAPPER_ACTIVITY_TYPE, mr.getName(), mr.getParameterTypes(), mr.getReturnType());
    }

    private static Opcodes opcodesFor(byte[] raw) {
        if (raw.length >= 8 && raw[0] == 'd' && raw[1] == 'e' && raw[2] == 'x' && raw[3] == '\n') {
            try {
                int ver = Integer.parseInt(new String(raw, 4, 3, StandardCharsets.US_ASCII));
                return Opcodes.forDexVersion(ver);
            } catch (Throwable ignored) {
            }
        }
        return Opcodes.getDefault();
    }
}

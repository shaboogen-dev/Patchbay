package bml.nitro.internal;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import bitwig.obf.BgP; // a Nitro atom: one program of a device, modulator or module
import bitwig.obf.FDM; // a data array component: ay_() its ID, UNj() its values, ODA() its declared size
import bitwig.obf.Mdi; // the Nitro atom's saved fields
import com.bitwig.base.serial.file.CuM; // a document reader
import com.bitwig.flt.document.file.Uev; // Bitwig's document readers, one per kind
import com.bitwig.nitro.NitroFile; // Bitwig's Nitro decoder

/**
 * Whether Bitwig can decode the Nitro code embedded in a file. A device, modulator or module stores
 * each of its programs either as source text or compiled; the compiled form is specific to Bitwig
 * versions (6.1.7 can't decode what 6.1.4 and earlier wrote, and the other way round), and a program
 * that doesn't decode makes the audio engine stop when the file is inserted. The file is read with
 * Bitwig's own reader for its kind, and every embedded program (one not loaded from Bitwig's own
 * library by path) must decode with Bitwig's own decoder, as text or compiled. No data array in the
 * file may hold more than {@link #MAX_ARRAY_VALUES} values. Verdicts are kept per file until it changes.
 */
final class CodeCheck {
    /** A file refused, and why, in words for the user. */
    record Refusal(String name, String message) {
    }

    private static final Refusal PASS = new Refusal(null, null);
    private static final int MAX_OBJECTS = 500_000;
    /**
     * The most values one data array may hold. The audio engine stops as soon as a module with a larger array is added:
     * in testing, one array of 8208 floats (32,832 bytes) stopped it on add, and 4104 floats (16,416 bytes) worked. That
     * fits a 32 KiB limit inside the engine (inferred: the exact number isn't in Bitwig's Java code, which allows 65,536).
     * 4096 floats (16 KiB) leaves a margin under the size known to work. Edits, undo and redo never change a size.
     */
    static final int MAX_ARRAY_VALUES = 4096;
    /** Path -> stamp and verdict (PASS or a refusal). */
    private static final Map<String, Object[]> VERDICTS = new ConcurrentHashMap<>();
    /** Set while a file is being read for the check, so nested loads aren't checked again. */
    private static final ThreadLocal<Boolean> CHECKING = new ThreadLocal<>();

    private CodeCheck() {
    }

    /**
     * The refusal for a file, or null when it passes or can't be checked (Bitwig's readers aren't
     * ready yet, or the file can't be read: Bitwig's own load then reports that as it always does).
     */
    static Refusal refusal(File file) {
        String kind = DeviceScan.kindOf(file.getName());
        if (kind == null || Boolean.TRUE.equals(CHECKING.get())) return null;
        String key = file.getAbsoluteFile().toPath().normalize().toString();
        String stamp = NitroRegistration.stamp(file);
        Object[] known = VERDICTS.get(key);
        if (known != null && known[0].equals(stamp)) return known[1] == PASS ? null : (Refusal) known[1];
        CuM reader = reader(kind);
        if (reader == null) return null; // too early in Bitwig's start: not checked, not remembered
        Refusal verdict = PASS;
        CHECKING.set(Boolean.TRUE);
        try {
            Object model = reader.cfM(file); // Bitwig's own read of the file
            List<BgP> programs = new ArrayList<>();
            List<FDM> arrays = new ArrayList<>();
            String name = file.getName().substring(0, file.getName().lastIndexOf('.'));
            if (!collect(model, programs, arrays)) {
                RegistrarConfig.MOD.log("code check: " + file + " is too large to check; allowed");
            } else if ((verdict = oversized(name, arrays)) != PASS) {
                RegistrarConfig.MOD.log("code check: refusing " + file + ": " + verdict.message());
            } else {
                int failed = 0;
                for (BgP program : programs) {
                    Mdi saved = program;
                    if (saved.hUR) continue; // loaded from Bitwig's own library by path
                    byte[] code = saved.IwV;
                    if (code == null || code.length == 0) continue;
                    if (!decodes(code)) failed++;
                }
                if (failed > 0) {
                    verdict = new Refusal(name, name + " wasn't loaded: it was made for another version of Bitwig and can't run on this one");
                    RegistrarConfig.MOD.log("code check: refusing " + file + ": " + failed + " of its " + programs.size()
                        + " Nitro programs don't decode on this Bitwig version");
                }
            }
        } catch (Throwable t) {
            RegistrarConfig.report("code check of " + file, t); // Bitwig's own load reports what's wrong with the file
        } finally {
            CHECKING.remove();
        }
        VERDICTS.put(key, new Object[]{stamp, verdict});
        return verdict == PASS ? null : verdict;
    }

    /** The refusal for the file's largest data array over {@link #MAX_ARRAY_VALUES} values, or PASS. */
    static Refusal oversized(String name, List<FDM> arrays) {
        FDM worst = null;
        int most = MAX_ARRAY_VALUES;
        for (FDM array : arrays) {
            int n = size(array);
            if (n > most) { most = n; worst = array; }
        }
        if (worst == null) return PASS;
        String id = worst.ay_(); // ay_(): the array's ID
        return new Refusal(name, name + " wasn't loaded: its data array " + (id == null || id.isEmpty() ? "" : id + " ") + "holds " + most
            + " values, more than the " + MAX_ARRAY_VALUES + " Bitwig's audio engine can take");
    }

    /** A data array's size: its declared size or its values, whichever is larger. */
    static int size(FDM array) {
        float[] values = array.UNj(); // UNj(): the values
        return Math.max(values == null ? 0 : values.length, array.ODA()); // ODA(): the declared size
    }

    /** Whether Bitwig decodes an embedded program, as source text or compiled. */
    private static boolean decodes(byte[] code) {
        try {
            NitroFile.cfM(NitroFile.cfM, code); // compiled
            return true;
        } catch (Throwable ignored) {
        }
        try {
            NitroFile.cfM(NitroFile.cfM, code, "check.nitro"); // source text
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Bitwig's document reader for a kind, or null before Bitwig has set them up. */
    static CuM reader(String kind) {
        try {
            return switch (kind) {
                case "DEVICE" -> Uev.FzB();
                case "MODULATOR" -> Uev.IwV();
                case "MODULE" -> Uev.UNj();
                default -> null;
            };
        } catch (Throwable t) {
            return null;
        }
    }

    /** Collects the Nitro atoms and data arrays of a read document; false when it is too large to walk. */
    static boolean collect(Object root, List<BgP> out, List<FDM> arrays) {
        Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        List<Object> todo = new ArrayList<>();
        todo.add(root);
        while (!todo.isEmpty()) {
            Object o = todo.remove(todo.size() - 1);
            if (o == null || !seen.add(o)) continue;
            if (seen.size() > MAX_OBJECTS) return false;
            if (o instanceof BgP program) out.add(program);
            if (o instanceof FDM array) arrays.add(array);
            Class<?> type = o.getClass();
            if (type.isArray()) {
                if (!type.getComponentType().isPrimitive()) Collections.addAll(todo, (Object[]) o);
                continue;
            }
            if (o instanceof Map<?, ?> map) {
                todo.addAll(map.values());
                continue;
            }
            if (o instanceof Collection<?> collection) {
                todo.addAll(collection);
                continue;
            }
            String name = type.getName();
            if (name.startsWith("java.") || name.startsWith("javax.") || name.startsWith("jdk.") || name.startsWith("sun.")
                || o instanceof Class || o instanceof Enum) continue;
            for (Class<?> c = type; c != null && c != Object.class; c = c.getSuperclass()) {
                for (Field f : c.getDeclaredFields()) {
                    if (Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive()) continue;
                    try {
                        f.setAccessible(true);
                        todo.add(f.get(o));
                    } catch (Throwable ignored) {
                    }
                }
            }
        }
        return true;
    }
}

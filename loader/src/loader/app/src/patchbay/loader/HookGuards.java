package patchbay.loader;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * A mod's exceptions stay out of Bitwig's code. Each hook call in a patched Bitwig class goes to a guard
 * method the preparer adds to that same class instead of straight to the mod's hook method:
 *
 * <pre>
 * private static synthetic R bml$hook$mod$hook(params) {
 *     try { return Hooks.hook(params); }
 *     catch (Throwable t) { HookFailures.failed("mod", "hook", outcome, t); fallback }
 * }
 * </pre>
 *
 * The patchers are told the guard is the bridge (same descriptor, owner = the class itself), and the
 * guards are added once every hook on the class is in. The fallback is what Bitwig does without the hook:
 * {@link Fallback#RETURN} for a hook returning void (ENTRY, BEFORE_RETURN, OVERRIDE_AFTER_SUPER /
 * BEFORE_SUPER); {@link Fallback#RETURN_FIRST} for WRAP_RETURN (the value the method was returning);
 * {@link Fallback#REPLAY} for REPLACE_CALL (Bitwig's original call, with the same arguments, which is
 * legal from the guard because it is in the class that made the call); and {@link Fallback#RETHROW},
 * logged and thrown on as before, where there is nothing to fall back to (OVERRIDE_INSTEAD, whose
 * super call can't be made from a static method, and a call the guard couldn't make, such as
 * INVOKESPECIAL).
 *
 * <p>A hook's declared exceptions ({@code "throwing"}, {@link Guard#throwing()}) are tested first in the handler:
 * an instance of one is logged ({@code HookFailures.vetoed}) and thrown on, before any fallback. The first caught
 * exception of a hook that could have declared one logs {@link #HINT}.
 *
 * <p>Cost when the hook doesn't throw: one extra static call per hook call, which the JIT inlines; the
 * exception range costs nothing until something is thrown.
 */
final class HookGuards {
    private HookGuards() {}

    enum Fallback { RETURN, RETURN_FIRST, REPLAY, RETHROW }

    /** The call a REPLAY guard makes: Bitwig's original instruction. */
    record Call(int opcode, String owner, String name, String desc, boolean ownerInterface) {}

    /** One guard: its name and descriptor (the hook method's), the hook method it calls, and what it does on a throw. */
    record Guard(String name, String desc, String helperOwner, String helperMethod, String modId, String hookId,
                 Fallback fallback, Call replay, List<String> throwing, String hint) {
        Guard(String name, String desc, String helperOwner, String helperMethod, String modId, String hookId,
              Fallback fallback, Call replay) {
            this(name, desc, helperOwner, helperMethod, modId, hookId, fallback, replay, List.of(), "");
        }
        String outcome() {
            return switch (fallback) {
                case RETURN -> "Bitwig carried on as if the hook did nothing";
                case RETURN_FIRST -> "Bitwig carried on with the value it was returning";
                case REPLAY -> "Bitwig made its original call instead";
                case RETHROW -> "This kind of hook has nothing to fall back to, so the error was passed on to Bitwig";
            };
        }
    }

    static final String REPORTER = "patchbay/loader/runtime/HookFailures";
    static final String REPORTER_DESC = "(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/Throwable;)V";
    static final String VETO_DESC = "(Ljava/lang/String;Ljava/lang/String;Ljava/lang/Throwable;)V";
    /** Logged the first time a hook that could have declared {@code throwing} has an exception caught. */
    static final String HINT = "If this hook meant to stop Bitwig, declare the exception with @Hook(throwing = ...)";
    private static final int ACC_PRIVATE = 0x0002, ACC_STATIC = 0x0008, ACC_SYNTHETIC = 0x1000, ACC_INTERFACE = 0x0200,
        ACC_PUBLIC = 0x0001, ACC_PROTECTED = 0x0004;

    /** The guard's method name for a hook: readable in a stack trace. */
    static String name(String modId, String hookId) {
        return "bml$hook$" + safe(modId) + "$" + safe(hookId);
    }
    private static String safe(String s) {
        StringBuilder b = new StringBuilder(s.length());
        for (char c : s.toCharArray()) b.append(c < 128 && (Character.isLetterOrDigit(c) || c == '_' || c == '-') ? c : '_');
        return b.toString();
    }

    /** Whether guards can live in this class: not an interface (a static call there needs an interface
     *  method reference the patchers don't write), and a classfile with stack map frames (major 50+). */
    static boolean canHost(byte[] classBytes) throws IOException {
        ClassFile c = ClassFile.parse(classBytes);
        return (c.access & ACC_INTERFACE) == 0 && c.major >= 50;
    }

    // ------------------------------------------------------------------------------------ REPLAY planning

    /**
     * The original call a REPLACE_CALL guard may make from {@code host}, or null when it can't (the guard
     * then logs and throws on). {@code classes} gives a class's bytes by internal name (Bitwig's jars and
     * the JDK), or null. The call is legal in the original method; from a static method of the same class
     * it is legal too, except INVOKESPECIAL, and a protected member of another package reached through a
     * receiver that isn't this class, which are refused here.
     */
    static Call replay(String host, String opcode, String owner, String name, String desc, String bridgeDesc,
                       Function<String, byte[]> classes) {
        int op = switch (opcode) { case "INVOKESTATIC" -> 0xb8; case "INVOKEVIRTUAL" -> 0xb6; case "INVOKEINTERFACE" -> 0xb9; default -> 0; };
        if (op == 0) return null;
        try {
            byte[] ownerBytes = classes.apply(owner);
            if (ownerBytes == null) return null;
            boolean ownerInterface = (ClassFile.parse(ownerBytes).access & ACC_INTERFACE) != 0;
            if ((op == 0xb9) != ownerInterface && op != 0xb8) return null;
            Resolved r = resolve(owner, name, desc, classes, 0);
            if (r == null) return null;
            if (((r.access & ACC_STATIC) != 0) != (op == 0xb8)) return null;
            if (!accessible(host, owner, r, op, classes)) return null;
            if (casts(op, owner, desc, bridgeDesc) == null) return null;
            return new Call(op, owner, name, desc, ownerInterface);
        } catch (IOException | RuntimeException ex) {
            return null;
        }
    }
    private record Resolved(String declaringClass, int access) {}
    private static Resolved resolve(String cls, String name, String desc, Function<String, byte[]> classes, int depth) throws IOException {
        if (cls == null || depth > 64) return null;
        byte[] b = classes.apply(cls);
        if (b == null) return null;
        ClassFile c = ClassFile.parse(b);
        Integer access = c.methods.get(name + desc);
        if (access != null) return new Resolved(cls, access);
        Resolved up = resolve(c.superName, name, desc, classes, depth + 1);
        if (up != null) return up;
        for (String i : c.interfaces) { Resolved r = resolve(i, name, desc, classes, depth + 1); if (r != null) return r; }
        return null;
    }
    private static boolean accessible(String host, String owner, Resolved r, int op, Function<String, byte[]> classes) throws IOException {
        int a = r.access;
        if ((a & ACC_PUBLIC) != 0) return true;
        boolean samePackage = pkg(host).equals(pkg(r.declaringClass));
        if ((a & ACC_PRIVATE) != 0) return host.equals(r.declaringClass) || nest(host, classes).equals(nest(r.declaringClass, classes));
        if ((a & ACC_PROTECTED) == 0) return samePackage;
        if (samePackage) return true;
        // protected, another package: the host must be a subclass of the declaring class, and for an
        // instance call the receiver's type must be the host or a subclass of it.
        if (!isSubclass(host, r.declaringClass, classes)) return false;
        return op == 0xb8 || isSubclass(owner, host, classes);
    }
    private static boolean isSubclass(String cls, String ancestor, Function<String, byte[]> classes) throws IOException {
        for (int i = 0; cls != null && i < 64; i++) {
            if (cls.equals(ancestor)) return true;
            byte[] b = classes.apply(cls);
            if (b == null) return false;
            cls = ClassFile.parse(b).superName;
        }
        return false;
    }
    /** A class's nest host (JVMS 4.7.28): private members are shared within a nest. */
    private static String nest(String cls, Function<String, byte[]> classes) throws IOException {
        byte[] b = classes.apply(cls);
        if (b == null) return "?" + cls;
        String host = ClassFile.parse(b).nestHost;
        return host == null ? cls : host;
    }
    private static String pkg(String internal) { int i = internal.lastIndexOf('/'); return i < 0 ? "" : internal.substring(0, i); }

    /** For each value the replayed call takes (receiver first), the cast to apply to the guard's own
     *  parameter ("" none), or null when the bridge's types can't be turned into the call's. */
    private static List<String> casts(int op, String owner, String desc, String bridgeDesc) {
        List<String> want = new ArrayList<>();
        if (op != 0xb8) want.add("L" + owner + ";");
        want.addAll(params(desc));
        List<String> have = params(bridgeDesc);
        if (have.size() != want.size()) return null;
        List<String> out = new ArrayList<>();
        for (int i = 0; i < want.size(); i++) {
            String w = want.get(i), h = have.get(i);
            if (w.equals(h)) out.add("");
            else if (ref(w) && ref(h)) out.add(w);
            else return null;
        }
        String wr = ret(desc), hr = ret(bridgeDesc);
        if (!wr.equals(hr) && !(ref(wr) && ref(hr))) return null;
        return out;
    }
    private static boolean ref(String d) { return d.startsWith("L") || d.startsWith("["); }

    // ------------------------------------------------------------------------------------ adding guards

    /** The class with the guards added as private static synthetic methods. */
    static byte[] add(byte[] data, List<Guard> guards) throws IOException {
        if (guards.isEmpty()) return data;
        ClassFile c = ClassFile.parse(data);
        Pool pool = new Pool(c);
        ByteArrayOutputStream methods = new ByteArrayOutputStream();
        for (Guard g : guards) {
            if (c.methods.containsKey(g.name() + g.desc())) throw new IOException("guard " + g.name() + g.desc() + " already exists in " + c.thisName);
            methods.write(method(g, pool, c));
        }
        if (pool.next > 0xffff) throw new IOException("constant pool overflow adding hook guards to " + c.thisName);
        int mc = u2(data, c.methodsCountAt);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(data, 0, 8);
        out.write(p2(pool.next));
        out.write(data, 10, c.cpEnd - 10);
        out.write(pool.bytes.toByteArray());
        out.write(data, c.cpEnd, c.methodsCountAt - c.cpEnd);
        out.write(p2(mc + guards.size()));
        out.write(data, c.methodsCountAt + 2, c.methodsEnd - (c.methodsCountAt + 2));
        out.write(methods.toByteArray());
        out.write(data, c.methodsEnd, data.length - c.methodsEnd);
        return out.toByteArray();
    }

    private static byte[] method(Guard g, Pool pool, ClassFile c) throws IOException {
        List<String> ps = params(g.desc());
        String ret = ret(g.desc());
        int slots = 0;
        for (String p : ps) slots += width(p);
        ByteArrayOutputStream code = new ByteArrayOutputStream();
        int stack = Math.max(slots, 1);
        loadAll(code, ps, null, pool);
        code.write(0xb8); code.write(p2(pool.methodRef(g.helperOwner().replace('.', '/'), g.helperMethod(), g.desc(), false)));
        int tryEnd = code.size();
        code.write(returnOp(ret));
        int handler = code.size();
        int t = slots;
        store(code, 0x3a, t);
        // Declared exceptions (@Hook throwing): each type is tested in turn and, on a match, logged and
        // thrown on. Each test's "no" branch lands on a frame with the Throwable in its local.
        List<Integer> afterTests = new ArrayList<>();
        for (String type : g.throwing()) {
            ByteArrayOutputStream veto = new ByteArrayOutputStream();
            ldc(veto, pool.string(g.modId()));
            ldc(veto, pool.string(g.hookId()));
            load(veto, 'L', t);
            veto.write(0xb8); veto.write(p2(pool.methodRef(REPORTER, "vetoed", VETO_DESC, false)));
            load(veto, 'L', t);
            veto.write(0xbf);
            load(code, 'L', t);
            code.write(0xc1); code.write(p2(pool.clazz(type)));
            code.write(0x99); code.write(p2(3 + veto.size()));
            code.write(veto.toByteArray());
            afterTests.add(code.size());
            stack = Math.max(stack, 3);
        }
        ldc(code, pool.string(g.modId()));
        ldc(code, pool.string(g.hookId()));
        ldc(code, pool.string(g.outcome()));
        ldc(code, pool.string(g.hint() == null ? "" : g.hint()));
        load(code, 'L', t);
        code.write(0xb8); code.write(p2(pool.methodRef(REPORTER, "failed", REPORTER_DESC, false)));
        stack = Math.max(stack, 5);
        switch (g.fallback()) {
            case RETURN -> {
                if (!ret.equals("V")) throw new IOException("guard " + g.name() + ": a void fallback needs a void hook, not " + g.desc());
                code.write(0xb1);
            }
            case RETURN_FIRST -> {
                if (ps.isEmpty() || !ref(ps.get(0)) || !ref(ret)) throw new IOException("guard " + g.name() + ": WRAP_RETURN needs an object first parameter and return: " + g.desc());
                load(code, 'L', 0);
                if (!ps.get(0).equals(ret) && !ret.equals("Ljava/lang/Object;")) { code.write(0xc0); code.write(p2(pool.clazz(classOf(ret)))); }
                code.write(0xb0);
            }
            case REPLAY -> {
                Call call = g.replay();
                List<String> casts = casts(call.opcode(), call.owner(), call.desc(), g.desc());
                if (casts == null) throw new IOException("guard " + g.name() + ": can't replay " + call);
                loadAll(code, ps, casts, pool);
                int ref = pool.methodRef(call.owner(), call.name(), call.desc(), call.ownerInterface());
                code.write(call.opcode()); code.write(p2(ref));
                if (call.opcode() == 0xb9) { int argSlots = 1; for (String p : params(call.desc())) argSlots += width(p); code.write(argSlots); code.write(0); }
                String callRet = ret(call.desc());
                if (!callRet.equals(ret) && !ret.equals("Ljava/lang/Object;")) { code.write(0xc0); code.write(p2(pool.clazz(classOf(ret)))); }
                code.write(returnOp(ret));
                stack = Math.max(stack, Math.max(slots, width(callRet)));
            }
            case RETHROW -> { load(code, 'L', t); code.write(0xbf); }
        }
        byte[] bytecode = code.toByteArray();
        // A frame at the handler: the parameters, and the Throwable on the stack. Then one after each
        // declared-exception test: the parameters and the Throwable in its local, nothing on the stack.
        ByteArrayOutputStream smt = new ByteArrayOutputStream();
        smt.write(p2(1 + afterTests.size()));
        smt.write(255); smt.write(p2(handler)); smt.write(p2(ps.size()));
        for (String p : ps) vtype(smt, p, pool);
        smt.write(p2(1)); smt.write(7); smt.write(p2(pool.clazz("java/lang/Throwable")));
        int last = handler;
        for (int at : afterTests) {
            smt.write(255); smt.write(p2(at - last - 1)); smt.write(p2(ps.size() + 1));
            for (String p : ps) vtype(smt, p, pool);
            smt.write(7); smt.write(p2(pool.clazz("java/lang/Throwable")));
            smt.write(p2(0));
            last = at;
        }
        byte[] frames = smt.toByteArray();
        ByteArrayOutputStream ca = new ByteArrayOutputStream();
        ca.write(p2(stack)); ca.write(p2(slots + 1));
        ca.write(p4(bytecode.length)); ca.write(bytecode);
        ca.write(p2(1)); ca.write(p2(0)); ca.write(p2(tryEnd)); ca.write(p2(handler)); ca.write(p2(pool.clazz("java/lang/Throwable")));
        ca.write(p2(1)); ca.write(p2(pool.utf8("StackMapTable"))); ca.write(p4(frames.length)); ca.write(frames);
        byte[] codeAttr = ca.toByteArray();
        ByteArrayOutputStream m = new ByteArrayOutputStream();
        m.write(p2(ACC_PRIVATE | ACC_STATIC | ACC_SYNTHETIC)); m.write(p2(pool.utf8(g.name()))); m.write(p2(pool.utf8(g.desc())));
        m.write(p2(1)); m.write(p2(pool.utf8("Code"))); m.write(p4(codeAttr.length)); m.write(codeAttr);
        if (bytecode.length > 0xffff) throw new IOException("guard too long");
        return m.toByteArray();
    }

    private static void loadAll(ByteArrayOutputStream code, List<String> ps, List<String> casts, Pool pool) throws IOException {
        int slot = 0;
        for (int i = 0; i < ps.size(); i++) {
            String p = ps.get(i);
            load(code, kind(p), slot);
            if (casts != null && !casts.get(i).isEmpty()) { code.write(0xc0); code.write(p2(pool.clazz(classOf(casts.get(i))))); }
            slot += width(p);
        }
    }
    private static char kind(String d) {
        return switch (d.charAt(0)) { case 'Z', 'B', 'C', 'S', 'I' -> 'I'; case 'J' -> 'J'; case 'F' -> 'F'; case 'D' -> 'D'; default -> 'L'; };
    }
    private static int width(String d) { return d.equals("J") || d.equals("D") ? 2 : d.equals("V") ? 0 : 1; }
    private static void load(ByteArrayOutputStream o, char k, int slot) {
        int base = "IJFDL".indexOf(k);
        if (slot <= 3) o.write(0x1a + 4 * base + slot);
        else if (slot <= 255) { o.write(0x15 + base); o.write(slot); }
        else { o.write(0xc4); o.write(0x15 + base); o.write(slot >>> 8); o.write(slot); }
    }
    private static void store(ByteArrayOutputStream o, int op, int slot) {
        if (slot <= 255) { o.write(op); o.write(slot); } else { o.write(0xc4); o.write(op); o.write(slot >>> 8); o.write(slot); }
    }
    private static void ldc(ByteArrayOutputStream o, int index) { o.write(0x13); o.write(index >>> 8); o.write(index); }
    private static int returnOp(String ret) {
        return switch (ret.charAt(0)) { case 'V' -> 0xb1; case 'Z', 'B', 'C', 'S', 'I' -> 0xac; case 'J' -> 0xad; case 'F' -> 0xae; case 'D' -> 0xaf; default -> 0xb0; };
    }
    /** A class constant's name for a descriptor: internal name for an object, the descriptor itself for an array. */
    private static String classOf(String d) { return d.startsWith("L") ? d.substring(1, d.length() - 1) : d; }
    private static void vtype(ByteArrayOutputStream o, String d, Pool pool) throws IOException {
        switch (kind(d)) {
            case 'I' -> o.write(1);
            case 'F' -> o.write(2);
            case 'D' -> o.write(3);
            case 'J' -> o.write(4);
            default -> { o.write(7); o.write(p2(pool.clazz(classOf(d)))); }
        }
    }

    static List<String> params(String desc) {
        List<String> out = new ArrayList<>();
        int i = 1;
        while (desc.charAt(i) != ')') {
            int s = i;
            while (desc.charAt(i) == '[') i++;
            if (desc.charAt(i) == 'L') i = desc.indexOf(';', i);
            i++;
            out.add(desc.substring(s, i));
        }
        return out;
    }
    static String ret(String desc) { return desc.substring(desc.indexOf(')') + 1); }

    // ------------------------------------------------------------------------------------ classfile reading

    /** What the guards need of a class: its constant pool (to reuse entries), its name, super and interfaces,
     *  its methods (name+descriptor -> access flags), and where the methods table starts and ends. */
    static final class ClassFile {
        int major, cpCount, cpEnd, access, methodsCountAt, methodsEnd;
        String thisName, superName, nestHost;
        final List<String> interfaces = new ArrayList<>();
        final Map<String, Integer> methods = new HashMap<>();
        String[] utf8;
        int[] tags, a, b;

        static ClassFile parse(byte[] d) throws IOException {
            if (d.length < 10 || u2(d, 0) != 0xcafe || u2(d, 2) != 0xbabe) throw new IOException("not a classfile");
            ClassFile c = new ClassFile();
            c.major = u2(d, 6);
            c.cpCount = u2(d, 8);
            c.utf8 = new String[c.cpCount]; c.tags = new int[c.cpCount]; c.a = new int[c.cpCount]; c.b = new int[c.cpCount];
            int o = 10;
            for (int i = 1; i < c.cpCount; i++) {
                int tag = d[o++] & 0xff;
                c.tags[i] = tag;
                switch (tag) {
                    case 1 -> { int n = u2(d, o); c.utf8[i] = new String(d, o + 2, n, StandardCharsets.UTF_8); o += 2 + n; }
                    case 3, 4 -> o += 4;
                    case 5, 6 -> { o += 8; i++; }
                    case 7, 8, 16, 19, 20 -> { c.a[i] = u2(d, o); o += 2; }
                    case 9, 10, 11, 12, 17, 18 -> { c.a[i] = u2(d, o); c.b[i] = u2(d, o + 2); o += 4; }
                    case 15 -> o += 3;
                    default -> throw new IOException("unsupported constant-pool tag " + tag);
                }
                if (o > d.length) throw new EOFException("truncated constant pool");
            }
            c.cpEnd = o;
            c.access = u2(d, o);
            c.thisName = c.className(u2(d, o + 2));
            int sup = u2(d, o + 4);
            c.superName = sup == 0 ? null : c.className(sup);
            int ic = u2(d, o + 6); o += 8;
            for (int i = 0; i < ic; i++, o += 2) c.interfaces.add(c.className(u2(d, o)));
            int fc = u2(d, o); o += 2;
            o = skipMembers(d, o, fc, null, c);
            c.methodsCountAt = o;
            int mc = u2(d, o); o += 2;
            c.methodsEnd = skipMembers(d, o, mc, c.methods, c);
            o = c.methodsEnd;
            int ac = u2(d, o); o += 2;
            for (int i = 0; i < ac && o + 6 <= d.length; i++) {
                int len = ((d[o + 2] & 0xff) << 24) | ((d[o + 3] & 0xff) << 16) | ((d[o + 4] & 0xff) << 8) | (d[o + 5] & 0xff);
                if ("NestHost".equals(c.utf8[u2(d, o)]) && len == 2) c.nestHost = c.className(u2(d, o + 6));
                o += 6 + len;
            }
            return c;
        }
        String className(int index) { return utf8[a[index]]; }
        private static int skipMembers(byte[] d, int o, int count, Map<String, Integer> into, ClassFile c) throws IOException {
            for (int i = 0; i < count; i++) {
                if (o + 8 > d.length) throw new EOFException("truncated member");
                int access = u2(d, o), name = u2(d, o + 2), desc = u2(d, o + 4), ac = u2(d, o + 6);
                if (into != null) into.put(c.utf8[name] + c.utf8[desc], access);
                o += 8;
                for (int j = 0; j < ac; j++) {
                    if (o + 6 > d.length) throw new EOFException("truncated attribute");
                    long n = ((long) (d[o + 2] & 0xff) << 24) | ((d[o + 3] & 0xff) << 16) | ((d[o + 4] & 0xff) << 8) | (d[o + 5] & 0xff);
                    o += 6 + (int) n;
                    if (o > d.length) throw new EOFException("truncated attribute");
                }
            }
            return o;
        }
    }

    /** Constants the guards need: an existing one is reused, a missing one appended once. */
    private static final class Pool {
        final ClassFile c;
        final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        final Map<String, Integer> added = new HashMap<>();
        int next;
        Pool(ClassFile c) { this.c = c; next = c.cpCount; }

        int utf8(String s) {
            for (int i = 1; i < c.cpCount; i++) if (c.tags[i] == 1 && s.equals(c.utf8[i])) return i;
            return add("U" + s, () -> {
                byte[] x = s.getBytes(StandardCharsets.UTF_8);
                bytes.write(1); bytes.write(x.length >>> 8); bytes.write(x.length); bytes.writeBytes(x);
            }, 1);
        }
        int clazz(String internal) {
            for (int i = 1; i < c.cpCount; i++) if (c.tags[i] == 7 && internal.equals(c.utf8[c.a[i]])) return i;
            Integer have = added.get("C" + internal);
            if (have != null) return have;
            int u = utf8(internal);
            return add("C" + internal, () -> { bytes.write(7); bytes.write(u >>> 8); bytes.write(u); }, 1);
        }
        int string(String s) {
            Integer have = added.get("S" + s);
            if (have != null) return have;
            int u = utf8(s);
            return add("S" + s, () -> { bytes.write(8); bytes.write(u >>> 8); bytes.write(u); }, 1);
        }
        int methodRef(String owner, String name, String desc, boolean iface) {
            String key = (iface ? "I" : "M") + owner + "." + name + desc;
            Integer have = added.get(key);
            if (have != null) return have;
            int cls = clazz(owner), n = utf8(name), d = utf8(desc);
            Integer natHave = added.get("N" + name + desc);
            int nat = natHave != null ? natHave : add("N" + name + desc, () -> { bytes.write(12); bytes.write(n >>> 8); bytes.write(n); bytes.write(d >>> 8); bytes.write(d); }, 1);
            return add(key, () -> { bytes.write(iface ? 11 : 10); bytes.write(cls >>> 8); bytes.write(cls); bytes.write(nat >>> 8); bytes.write(nat); }, 1);
        }
        private int add(String key, Runnable write, int size) {
            Integer have = added.get(key);
            if (have != null) return have;
            write.run();
            int index = next;
            next += size;
            added.put(key, index);
            return index;
        }
    }

    private static int u2(byte[] d, int o) { return ((d[o] & 0xff) << 8) | (d[o + 1] & 0xff); }
    private static byte[] p2(int v) { return new byte[]{(byte) (v >>> 8), (byte) v}; }
    private static byte[] p4(long v) { return new byte[]{(byte) (v >>> 24), (byte) (v >>> 16), (byte) (v >>> 8), (byte) v}; }

    /** Reads a class's bytes from a stream, or null. */
    static byte[] read(InputStream in) throws IOException {
        if (in == null) return null;
        try (in) { return in.readAllBytes(); }
    }
}

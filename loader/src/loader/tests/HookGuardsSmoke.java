package patchbay.loader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Adds hook guards to one class the way the preparer does, for smoke_hook_guards.py:
 * {@code <in.class> <out.class> <classes folder> <spec>...}, a spec being
 * {@code mod|hook|helperOwner|helperMethod|desc|FALLBACK} or, for REPLAY,
 * {@code mod|hook|helperOwner|helperMethod|desc|REPLAY|OPCODE|owner|name|desc}. A REPLAY the guard can't make
 * (HookGuards.replay gives null) becomes RETHROW and prints {@code NO_REPLAY <hook>}, as in the preparer.
 * Optional trailing fields: {@code throwing=a/B,c/D} (declared exceptions, internal names) and {@code hint}
 * (the preparer's throwing hint).
 */
public final class HookGuardsSmoke {
    public static void main(String[] a) throws Exception {
        byte[] in = Files.readAllBytes(Path.of(a[0]));
        Path classes = Path.of(a[2]);
        String host = HookGuards.ClassFile.parse(in).thisName;
        if (!HookGuards.canHost(in)) throw new IllegalStateException("can't host guards: " + host);
        List<HookGuards.Guard> guards = new ArrayList<>();
        for (int i = 3; i < a.length; i++) {
            List<String> fields = new ArrayList<>(List.of(a[i].split("\\|")));
            List<String> throwing = new ArrayList<>();
            String hint = "";
            while (fields.getLast().startsWith("throwing=") || fields.getLast().equals("hint")) {
                String x = fields.removeLast();
                if (x.equals("hint")) hint = HookGuards.HINT;
                else throwing.addAll(List.of(x.substring("throwing=".length()).split(",")));
            }
            String[] f = fields.toArray(String[]::new);
            HookGuards.Fallback fallback = HookGuards.Fallback.valueOf(f[5]);
            HookGuards.Call call = null;
            if (fallback == HookGuards.Fallback.REPLAY) {
                call = HookGuards.replay(host, f[6], f[7], f[8], f[9], f[4], name -> {
                    try {
                        Path p = classes.resolve(name + ".class");
                        if (Files.isRegularFile(p)) return Files.readAllBytes(p);
                        return HookGuards.read(ClassLoader.getSystemResourceAsStream(name + ".class"));
                    } catch (Exception ex) { return null; }
                });
                if (call == null) { System.out.println("NO_REPLAY " + f[1]); fallback = HookGuards.Fallback.RETHROW; }
            }
            guards.add(new HookGuards.Guard(HookGuards.name(f[0], f[1]), f[4], f[2], f[3], f[0], f[1], fallback, call, throwing, hint));
        }
        Files.write(Path.of(a[1]), HookGuards.add(in, guards));
        System.out.println("GUARDS_ADDED " + guards.size());
    }
}

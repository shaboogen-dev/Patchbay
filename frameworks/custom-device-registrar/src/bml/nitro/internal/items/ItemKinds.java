package bml.nitro.internal.items;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * The panel item kinds the enabled mods declare, and which of them the framework uses. Plain Java with no Bitwig types,
 * so it runs the same in Bitwig and in the offline test.
 *
 * <p>A kind declared by exactly one mod is used. A kind declared by two or more mods is refused for all of them: no mod's
 * item silently replaces another's, whatever the mods are called or the order they load in. A kind that isn't a plain
 * name (letters, digits, '-', '_', '.') is refused too.
 */
final class ItemKinds {
    /** One declaration: a mod, a kind, the factory class it names. */
    record Declared(String modId, String kind, String factory) {
    }

    /** What to use and what was refused. */
    record Result(Map<String, Declared> used, Map<String, List<String>> refused, List<String> problems) {
    }

    static final Pattern NAME = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._-]*");

    private ItemKinds() {
    }

    static Result resolve(List<Declared> declared) {
        Map<String, List<Declared>> byKind = new LinkedHashMap<>();
        List<String> problems = new ArrayList<>();
        for (Declared d : declared) {
            if (d.kind() == null || !NAME.matcher(d.kind()).matches()) {
                problems.add("mod " + d.modId() + " declares the panel item kind \"" + d.kind() + "\", which isn't a plain name; refused");
                continue;
            }
            if (d.factory() == null || d.factory().isBlank()) {
                problems.add("mod " + d.modId() + " declares the panel item kind \"" + d.kind() + "\" with no factory class; refused");
                continue;
            }
            List<Declared> same = byKind.computeIfAbsent(d.kind(), k -> new ArrayList<>());
            if (same.stream().noneMatch(x -> x.modId().equals(d.modId()))) same.add(d);
        }
        Map<String, Declared> used = new LinkedHashMap<>();
        Map<String, List<String>> refused = new LinkedHashMap<>();
        for (var e : byKind.entrySet()) {
            if (e.getValue().size() == 1) {
                used.put(e.getKey(), e.getValue().get(0));
            } else {
                List<String> mods = e.getValue().stream().map(Declared::modId).sorted().toList();
                refused.put(e.getKey(), mods);
                problems.add("the panel item kind \"" + e.getKey() + "\" is declared by " + String.join(" and ", mods)
                             + "; refused for all of them until only one is enabled");
            }
        }
        return new Result(Collections.unmodifiableMap(used), Collections.unmodifiableMap(refused), List.copyOf(problems));
    }
}

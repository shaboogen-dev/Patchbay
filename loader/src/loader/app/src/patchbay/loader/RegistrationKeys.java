package patchbay.loader;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Names that only one mod may register with a framework, caught before launch.
 *
 * <p>A framework (the consumer of registrations) says in its own manifest which names in its
 * registrations' descriptors must be unique across mods:
 *
 * <pre>
 * "registration_keys": [ { "member": "panel_items", "name": "panel item kind" } ]
 * </pre>
 *
 * Each registration whose consumer is that framework claims the names of the JSON object at the
 * descriptor's top-level {@code member}. Two ticked mods claiming one name is an error that blocks
 * Load, naming both mods; the framework would otherwise refuse the name for both at runtime. Patchbay
 * reads only that object's names: what a name means stays the framework's.
 */
final class RegistrationKeys {
    private RegistrationKeys() {}

    /** One rule of a consumer: the descriptor member whose names are unique, and what a name is called. */
    record Rule(String member, String what) {}
    /** A mod's claim of one name with a consumer. */
    record Claim(String modId, String consumer, Rule rule, String key) {}
    /** Names claimed by the same two or more mods with one consumer and rule. */
    record Clash(String consumer, Rule rule, List<String> keys, List<String> modIds) {}

    /** The manifest's {@code registration_keys}; an invalid one is refused like any manifest error. */
    static List<Rule> rules(Map<String, Object> manifest) {
        Object raw = manifest.get("registration_keys");
        if (raw == null) return List.of();
        if (!(raw instanceof List<?> list)) throw new IllegalArgumentException("registration_keys must be an array");
        List<Rule> out = new ArrayList<>();
        Set<String> seen = new TreeSet<>();
        for (Object item : list) {
            if (!(item instanceof Map<?, ?> m) || !(m.get("member") instanceof String member) || !(m.get("name") instanceof String what)
                    || m.size() != 2)
                throw new IllegalArgumentException("each registration_keys entry needs exactly a member and a name");
            if (!member.matches("[A-Za-z][A-Za-z0-9_.-]*")) throw new IllegalArgumentException("registration_keys member is not a plain name: " + member);
            if (what.isBlank() || what.length() > 60) throw new IllegalArgumentException("registration_keys name must be 1 to 60 characters");
            if (!seen.add(member)) throw new IllegalArgumentException("registration_keys names member " + member + " twice");
            out.add(new Rule(member, what.strip()));
        }
        return List.copyOf(out);
    }

    /** The names a descriptor claims under {@code member}: the keys of that JSON object. None when the
     *  descriptor isn't a JSON object or has no such object; the framework reports a bad descriptor itself. */
    static Set<String> keys(Path descriptor, String member) {
        try {
            Map<String, Object> root = SimpleJson.object(SimpleJson.parse(Files.readString(descriptor, StandardCharsets.UTF_8)));
            if (root.get(member) instanceof Map<?, ?> m) {
                Set<String> out = new TreeSet<>();
                for (Object k : m.keySet()) out.add(String.valueOf(k));
                return out;
            }
        } catch (Exception ignored) {
        }
        return Set.of();
    }

    /** The claims of one mod's registrations with consumers that have rules ({@code rules}: consumer ID to its rules). */
    static List<Claim> claims(String modId, Collection<ProviderRegistrations.Entry> registrations, Map<String, List<Rule>> rules) {
        List<Claim> out = new ArrayList<>();
        for (ProviderRegistrations.Entry r : registrations) {
            for (Rule rule : rules.getOrDefault(r.consumer(), List.of()))
                for (String key : keys(r.descriptor(), rule.member())) out.add(new Claim(modId, r.consumer(), rule, key));
        }
        return out;
    }

    /** Names claimed by two or more mods, in a stable order. */
    static List<Clash> clashes(Collection<Claim> claims) {
        Map<String, TreeSet<String>> by = new TreeMap<>();
        Map<String, Claim> first = new TreeMap<>();
        for (Claim c : claims) {
            String k = c.consumer() + "\u0000" + c.rule().member() + "\u0000" + c.key();
            by.computeIfAbsent(k, x -> new TreeSet<>()).add(c.modId());
            first.putIfAbsent(k, c);
        }
        // One clash per consumer, rule and set of mods, holding all the names they share.
        Map<String, Clash> grouped = new TreeMap<>();
        for (var e : by.entrySet()) if (e.getValue().size() > 1) {
            Claim c = first.get(e.getKey());
            String g = c.consumer() + "\u0000" + c.rule().member() + "\u0000" + String.join(",", e.getValue());
            Clash have = grouped.get(g);
            List<String> keys = new ArrayList<>(have == null ? List.of() : have.keys());
            keys.add(c.key());
            grouped.put(g, new Clash(c.consumer(), c.rule(), List.copyOf(keys), List.copyOf(e.getValue())));
        }
        return List.copyOf(grouped.values());
    }

    /** "A and B both register the panel item kind "piano-roll" with Framework: Nitro Devices." ({@code name}: mod ID to its name.) */
    static String message(Clash c, java.util.function.Function<String, String> name) {
        List<String> names = c.modIds().stream().map(name).toList();
        String who = names.size() == 2 ? names.get(0) + " and " + names.get(1)
                : String.join(", ", names.subList(0, names.size() - 1)) + " and " + names.get(names.size() - 1);
        List<String> keys = c.keys().stream().map(k -> "\"" + k + "\"").toList();
        String what = keys.size() == 1 ? c.rule().what() + " " + keys.get(0)
                : c.rule().what() + "s " + String.join(", ", keys.subList(0, keys.size() - 1)) + " and " + keys.get(keys.size() - 1);
        return who + (names.size() == 2 ? " both" : " all") + " register the " + what + " with " + name.apply(c.consumer()) + ".";
    }
    /** "Untick A or B: only one mod can register a panel item kind." */
    static String remedy(Clash c, java.util.function.Function<String, String> name) {
        List<String> names = c.modIds().stream().map(name).toList();
        String who = names.size() == 2 ? names.get(0) + " or " + names.get(1)
                : "all but one of " + String.join(", ", names);
        return "Untick " + who + ": only one mod can register a " + c.rule().what() + ".";
    }
}

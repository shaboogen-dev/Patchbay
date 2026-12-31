package bml.preferences.internal;

import java.io.InputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.function.Supplier;

import bml.api.Bml;
import bml.preferences.Button;
import bml.preferences.Checkbox;
import bml.preferences.Choice;
import bml.preferences.FolderList;
import bml.preferences.NumberField;
import bml.preferences.TextChoice;
import bml.preferences.Page;
import bml.preferences.PreferenceProvider;
import bml.preferences.Preferences;
import bml.preferences.SearchList;
import bml.preferences.Section;
import bml.preferences.Steps;
import bml.preferences.internal.Controls.CheckboxControl;
import bml.preferences.internal.Controls.ChoiceControl;
import bml.preferences.internal.Controls.Control;
import bml.preferences.internal.Controls.NumberControl;
import bml.preferences.internal.Controls.StepsControl;

/** Every mod's declared controls, sections and pages. */
final class Registry {
    static final String FRAMEWORK = "preferences-composition-framework";
    static final Bml.Mod LOG = Bml.mod(FRAMEWORK);
    static final String ID = "[A-Za-z][A-Za-z0-9_.-]*";

    /** No declared position: after the positioned sections, by title. */
    static final int UNPLACED = Integer.MAX_VALUE;

    /**
     * A section, divider or page a mod declared, with its heading or sidebar label ("" for a section
     * without a heading, and for a divider); a section's description (or ""); whether a page is laid
     * out as a full page; a section's or divider's position on its page; whether it is a divider.
     */
    record Declared(String id, String label, String modId, String description, boolean full, int position, boolean divider) {
        Declared(String id, String label, String modId, String description, boolean full) {
            this(id, label, modId, description, full, UNPLACED, false);
        }
    }

    /** What one mod declares, collected before any of it is accepted. */
    static final class Declaration implements Preferences {
        final String modId;
        final List<Control> controls = new ArrayList<>();
        final Map<String, String> sections = new LinkedHashMap<>(); // section ID -> title
        final Map<String, String> pages = new LinkedHashMap<>(); // page ID -> label
        final Map<String, String> descriptions = new HashMap<>(); // section ID -> description
        final Set<String> fullPages = new HashSet<>(); // page IDs
        final Map<String, Integer> positions = new HashMap<>(); // section ID -> position
        final Map<String, Integer> dividers = new LinkedHashMap<>(); // <page ID>/<divider ID> -> position

        Declaration(String modId) {
            this.modId = modId;
        }

        private <T extends Control> T add(T control) {
            controls.add(control);
            return control;
        }

        @Override
        public Checkbox checkbox(String controlId, String label) {
            return add(new CheckboxControl(modId, controlId, label, nextOrder()));
        }

        @Override
        public Choice choice(String controlId, String label, String... options) {
            return add(new ChoiceControl(modId, controlId, label, nextOrder(), options, false));
        }

        @Override
        public Choice dropdown(String controlId, String label, String... options) {
            return add(new ChoiceControl(modId, controlId, label, nextOrder(), options, true));
        }

        @Override
        public TextChoice dropdown(String controlId, String label, Supplier<List<String>> options) {
            return add(new LiveControls.TextChoiceControl(modId, controlId, label, nextOrder(), options));
        }

        @Override
        public FolderList folders(String controlId, String label) {
            return add(new LiveControls.FolderListControl(modId, controlId, label, nextOrder()));
        }

        @Override
        public SearchList searchList(String controlId, String label) {
            return add(new LiveControls.SearchListControl(modId, controlId, label, nextOrder()));
        }

        @Override
        public NumberField number(String controlId, String label, double min, double max) {
            return add(new NumberControl(modId, controlId, label, nextOrder(), min, max, false));
        }

        @Override
        public NumberField slider(String controlId, String label, double min, double max) {
            return add(new NumberControl(modId, controlId, label, nextOrder(), min, max, true));
        }

        @Override
        public Steps steps(String controlId, String label, String... steps) {
            return add(new StepsControl(modId, controlId, label, nextOrder(), steps));
        }

        @Override
        public Button button(String controlId, String text, Runnable action) {
            return add(new LiveControls.ButtonControl(modId, controlId, text, nextOrder(), action));
        }

        @Override
        public Section section(Page page, String sectionId, String title, String description) {
            Section s = section(page, sectionId, title);
            if (description != null && !description.isBlank()) descriptions.put(s.id(), description);
            return s;
        }

        @Override
        public Page fullPage(String pageId, String label) {
            Page p = page(pageId, label);
            fullPages.add(p.id());
            return p;
        }

        @Override
        public Section section(Page page, String sectionId, int position) {
            Section s = declare(page, sectionId, "");
            positions.put(s.id(), position);
            return s;
        }

        @Override
        public Section section(Page page, String sectionId, String title, int position) {
            Section s = section(page, sectionId, title);
            positions.put(s.id(), position);
            return s;
        }

        @Override
        public void preview(Section section, Supplier<?> widget) {
            if (section == null) throw new IllegalArgumentException("a preview needs its section");
            if (widget == null) throw new IllegalArgumentException("the preview of " + section + " has no widget");
            GroupPreview.declare(modId, section, widget);
        }

        @Override
        public void divider(Section section, String dividerId) {
            if (section == null) throw new IllegalArgumentException("divider " + dividerId + " has no section");
            add(new Controls.DividerRow(modId, dividerId, nextOrder(), section));
        }

        @Override
        public void divider(Page page, String dividerId, int position) {
            if (page == null) throw new IllegalArgumentException("divider " + dividerId + " has no page");
            if (dividerId == null || !dividerId.matches(ID)) throw new IllegalArgumentException("invalid divider ID: " + dividerId);
            dividers.put(page.id() + "/" + dividerId, position);
        }

        @Override
        public Section section(Page page, String sectionId, String title) {
            if (title == null || title.isBlank()) throw new IllegalArgumentException("section " + sectionId + " has no title");
            return declare(page, sectionId, title);
        }

        private Section declare(Page page, String sectionId, String title) {
            if (page == null) throw new IllegalArgumentException("section " + sectionId + " has no page");
            if (sectionId == null || !sectionId.matches(ID)) throw new IllegalArgumentException("invalid section ID: " + sectionId);
            Section s = Section.of(page.id() + "/" + sectionId);
            if (BitwigSections.isBitwigs(s)) throw new IllegalArgumentException(s + " is one of Bitwig's sections; use Section.of(\"" + s + "\")");
            sections.put(s.id(), title);
            return s;
        }

        @Override
        public Page page(String pageId, String label) {
            if (pageId == null || !pageId.matches(ID)) throw new IllegalArgumentException("invalid page ID: " + pageId);
            if (label == null || label.isBlank()) throw new IllegalArgumentException("page " + pageId + " has no label");
            Page p = Page.of(pageId); // "patchbay" is the shared page's ID too
            if (BitwigSections.isBitwigs(p)) throw new IllegalArgumentException(pageId + " is one of Bitwig's pages");
            pages.put(p.id(), SHARED_PAGE.equals(p.id()) ? SHARED_LABEL : label); // the shared page is always shown as Patchbay
            return p;
        }
    }

    /** The page every mod shares for its options, by its ID; its sidebar label is the framework's, whatever label a mod gives. */
    static final String SHARED_PAGE = "mods", SHARED_LABEL = "Patchbay";

    private static final List<Control> CONTROLS = new ArrayList<>();
    private static final Map<String, Declared> SECTIONS = new LinkedHashMap<>(); // new sections by ID
    private static final Map<String, Declared> PAGES = new LinkedHashMap<>(); // mod pages by ID
    private static final Map<String, Declared> DIVIDERS = new LinkedHashMap<>(); // dividers by <page ID>/<divider ID>
    private static int order;
    private static boolean loaded;

    private Registry() {
    }

    private static synchronized int nextOrder() {
        return order++;
    }

    /** Asks every registered provider for its controls. Once, before Settings is first built. */
    static synchronized void load() {
        if (loaded) return;
        loaded = true;
        for (Bml.Registration reg : Bml.registrations(FRAMEWORK)) {
            Declaration d = new Declaration(reg.modId());
            try {
                Properties p = new Properties();
                try (InputStream in = Files.newInputStream(reg.descriptor())) {
                    p.load(in);
                }
                if (!"1".equals(p.getProperty("api.version", "").trim()))
                    throw new IllegalArgumentException("api.version must be 1 in " + reg.descriptor());
                String className = p.getProperty("provider.class", "").trim();
                Class<?> type = Class.forName(className, true, Registry.class.getClassLoader());
                ((PreferenceProvider) type.getConstructor().newInstance()).declare(d);
            } catch (Throwable t) {
                LOG.log("mod " + reg.modId() + ": Settings controls skipped", t);
                continue;
            }
            accept(d);
        }
        int shown = 0;
        for (Control c : CONTROLS) {
            String why = unplaced(c.section);
            if (why != null) LOG.log("control " + c.who() + " not shown: " + why);
            else shown++;
        }
        LOG.log("loaded " + shown + " Settings control(s) from " + CONTROLS.stream().map(c -> c.modId).distinct().count() + " mod(s)");
    }

    /** Accepts what a mod declared: its pages and sections, then its complete controls. */
    static synchronized void accept(Declaration d) {
        for (var p : d.pages.entrySet()) {
            Declared earlier = PAGES.putIfAbsent(p.getKey(), new Declared(p.getKey(), p.getValue(), d.modId, "", d.fullPages.contains(p.getKey())));
            if (earlier != null && !earlier.label().equals(p.getValue()))
                LOG.log("mod " + d.modId + ": page " + p.getKey() + " is already declared by " + earlier.modId() + " as \"" + earlier.label() + "\"; that one is used");
        }
        for (var s : d.sections.entrySet()) {
            int position = d.positions.getOrDefault(s.getKey(), UNPLACED);
            Declared earlier = SECTIONS.putIfAbsent(s.getKey(), new Declared(s.getKey(), s.getValue(), d.modId, d.descriptions.getOrDefault(s.getKey(), ""), false, position, false));
            if (earlier != null && (!earlier.label().equals(s.getValue()) || earlier.position() != position))
                LOG.log("mod " + d.modId + ": section " + s.getKey() + " is already declared by " + earlier.modId() + " as \"" + earlier.label() + "\""
                        + (earlier.position() == UNPLACED ? "" : " at " + earlier.position()) + "; that one is used");
        }
        for (var v : d.dividers.entrySet()) {
            Declared earlier = DIVIDERS.putIfAbsent(v.getKey(), new Declared(v.getKey(), "", d.modId, "", false, v.getValue(), true));
            if (earlier != null && earlier.position() != v.getValue())
                LOG.log("mod " + d.modId + ": divider " + v.getKey() + " is already declared by " + earlier.modId() + " at " + earlier.position() + "; that one is used");
        }
        Set<String> ids = new HashSet<>();
        for (Control c : CONTROLS) if (c.modId.equals(d.modId)) ids.add(c.id);
        for (Control c : d.controls) {
            String why = c.incomplete();
            if (why != null) LOG.log("control " + c.who() + " skipped: " + why);
            else if (!ids.add(c.id)) LOG.log("control " + c.who() + " skipped: the mod already has a control with that ID");
            else {
                CONTROLS.add(c);
                if (loaded && unplaced(c.section) != null) LOG.log("control " + c.who() + " not shown: " + unplaced(c.section));
            }
        }
    }

    /** Why controls in this section can't be shown, or null. */
    private static String unplaced(Section s) {
        if (BitwigSections.isBitwigs(s)) return null;
        if (!SECTIONS.containsKey(s.id())) return "unknown section " + s;
        Page page = s.page();
        if (!BitwigSections.isBitwigs(page) && !PAGES.containsKey(page.id())) return "unknown page " + page;
        return null;
    }

    /** The order of a section's mod controls: by mod name, then mod ID, then as declared. */
    private static final Comparator<Control> ORDER = Comparator.comparing((Control c) -> modName(c.modId), String.CASE_INSENSITIVE_ORDER)
            .thenComparing(c -> c.modId).thenComparingInt(c -> c.order);

    /** Mod names by mod ID, looked up once: sorting asks for them at every comparison. */
    private static final Map<String, String> NAMES = new HashMap<>();

    private static String modName(String modId) {
        return NAMES.computeIfAbsent(modId, id -> {
            try {
                return Bml.mod(id).name();
            } catch (Throwable notEnabled) {
                return id;
            }
        });
    }

    /** The mods' controls in a section, in display order. */
    static synchronized List<Control> controls(Section section) {
        List<Control> out = new ArrayList<>();
        if (unplaced(section) != null) return out;
        for (Control c : CONTROLS) if (c.section.equals(section)) out.add(c);
        out.sort(ORDER);
        return out;
    }

    private static boolean hasControls(Section section) {
        if (unplaced(section) != null) return false;
        for (Control c : CONTROLS) if (c.section.equals(section)) return true;
        return false;
    }

    /** Positioned first, lowest first; then the others alphabetical by title (a section without one first). */
    private static final Comparator<Declared> PLACE = Comparator.comparingInt(Declared::position)
            .thenComparing(Declared::label, String.CASE_INSENSITIVE_ORDER).thenComparing(Declared::id);

    /** The new sections on a page that have controls, in order. */
    static synchronized List<Declared> sections(Page page) {
        List<Declared> out = new ArrayList<>();
        for (Declared s : SECTIONS.values())
            if (Section.of(s.id()).page().equals(page) && hasControls(Section.of(s.id()))) out.add(s);
        out.sort(PLACE);
        return out;
    }

    /**
     * The new sections on a page that have controls, with the page's dividers among them by position.
     * A divider is kept only between two sections, once: none first, last or right after another.
     */
    static synchronized List<Declared> items(Page page) {
        List<Declared> all = new ArrayList<>(sections(page));
        for (Declared v : DIVIDERS.values()) if (v.id().startsWith(page.id() + "/")) all.add(v);
        all.sort(PLACE);
        List<Declared> out = new ArrayList<>();
        for (Declared item : all) {
            if (item.divider() && (out.isEmpty() || out.get(out.size() - 1).divider())) continue;
            out.add(item);
        }
        while (!out.isEmpty() && out.get(out.size() - 1).divider()) out.remove(out.size() - 1);
        return out;
    }

    /** The mods' pages, alphabetical by label. */
    static synchronized List<Declared> pages() {
        List<Declared> out = new ArrayList<>(PAGES.values());
        out.sort(Comparator.comparing(Declared::label, String.CASE_INSENSITIVE_ORDER).thenComparing(Declared::id));
        return out;
    }
}

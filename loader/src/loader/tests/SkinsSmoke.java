package patchbay.loader;

import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.lang.reflect.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.List;

/**
 * Patchbay's looks, without starting Bitwig, over a test install (one with config/portable):
 *   java -cp "patchbay.jar;tests-classes" patchbay.loader.SkinsSmoke <test install> <png folder>
 *
 * 1. Skin files: keys in any spelling, comments, bad lines noted, missing keys keep the brand look.
 * 2. Every colour comes from the skin: a probe skin gives every key a colour of its own; each page (Mods, a selected
 *    mod, Maps, Errors, Sessions, Settings, a README) is rendered, and a pixel left in a brand-look colour is a
 *    colour that didn't come from the skin.
 * 3. Applied at once: the window started in the probe skin is switched to Patchbay, Light and Match my Bitwig
 *    theme and back to the probe, live, and each page must render as it did when the window started in it.
 * 4. Match my Bitwig theme: with a theme chosen in Framework: Themes' settings, its colours are used.
 * Writes <look>-<page>.png for each look, restores the install's look, and prints SKINS_SMOKE_OK.
 */
public class SkinsSmoke {
    static final String[] PAGES = {"MODS", "MODS-selected", "MAPS", "ERRORS", "SESSIONS", "SETTINGS", "READER"};

    public static void main(String[] a) throws Exception {
        Path root = Path.of(a[0]), out = Path.of(a[1]);
        Files.createDirectories(out);
        if (!Files.exists(root.resolve("config/portable"))) throw new IllegalStateException("not a test install: " + root);
        BmlPaths paths = new BmlPaths(root);
        parseChecks();

        // the probe skin: a colour per key that the brand look doesn't use
        Set<Integer> defaults = new HashSet<>();
        for (Color c : PatchbayStyle.DEFAULTS.values()) defaults.add(c.getRGB() & 0xFFFFFF);
        Map<String, Color> probe = new LinkedHashMap<>();
        int i = 0;
        for (String key : PatchbayStyle.DEFAULTS.keySet()) {
            Color c;
            do { i++; c = Color.getHSBColor((i * 0.618034f) % 1f, 0.55f + (i % 3) * 0.15f, 0.35f + (i % 4) * 0.17f); }
            while (defaults.contains(c.getRGB() & 0xFFFFFF));
            probe.put(key, c);
        }
        Path skins = Skins.userFolder(paths);
        Files.createDirectories(skins);
        Path probeFile = skins.resolve("Probe.properties");
        Files.writeString(probeFile, Skins.write(probe, "SkinsSmoke's probe skin (deleted when it finishes)"), StandardCharsets.UTF_8);
        if (!Skins.parse(Files.readString(probeFile)).palette().equals(probe)) throw new AssertionError("probe skin doesn't read back");

        // a theme for Match my Bitwig theme, chosen in Framework: Themes' settings
        Path themeSettings = paths.modData(Skins.THEMES_MOD).resolve("settings.properties");
        byte[] savedThemeSettings = Files.exists(themeSettings) ? Files.readAllBytes(themeSettings) : null;
        Path themeDir = Files.createTempDirectory("skins-smoke-themes");
        Files.writeString(themeDir.resolve("Smoke Theme.bte"), "// test\nWindow background: #101820\nGrey 0: #101820\nGrey 1: #182430\n"
                + "Grey 2: #203040\nGrey 3: #283C50\nGrey 4: #304860\nGrey 5: #385470\nGrey 6: #406080\nDefault text: #F0E8D8\n"
                + "Accent (default): #E0A020\nWarning: #E04040\n");
        Files.createDirectories(themeSettings.getParent());
        Properties tp = new Properties();
        if (savedThemeSettings != null) tp.load(new java.io.ByteArrayInputStream(savedThemeSettings));
        tp.setProperty("colours", "Smoke Theme");
        tp.setProperty("theme_folders", themeDir.toString());
        try (var w = Files.newBufferedWriter(themeSettings, StandardCharsets.UTF_8)) { tp.store(w, null); }
        Skins.Read matched = Skins.matchTheme(paths);
        if (!matched.palette().get("accent").equals(new Color(0xE0A020)) || !matched.palette().get("background").equals(new Color(0x182430))
                || !matched.palette().get("text").equals(new Color(0xF0E8D8)) || !matched.notes().isEmpty())
            throw new AssertionError("Match my Bitwig theme: " + matched);

        BmlConfig config = new BmlConfig(paths);
        config.load();
        String savedLook = config.look();
        boolean savedMatch = config.matchTheme();
        List<String> failures = new ArrayList<>();
        try {
            config.setLook(Skins.SKIN + "Probe");
            config.setMatchTheme(false);
            config.save();
            PatchbayWindow[] win = new PatchbayWindow[1];
            SwingUtilities.invokeAndWait(() -> { try {
                BmlService service = new BmlService(paths);
                Skins.applyChosen(service);
                PatchbayStyle.install();
                win[0] = new PatchbayWindow(service);
                win[0].show();
                frame(win[0]).setSize(1250, 835);
            } catch (Exception e) { throw new RuntimeException(e); } });
            Thread.sleep(2500);
            Map<String, BufferedImage> started = shots(win[0], out, "probe");
            for (var e : started.entrySet()) {
                String left = leftovers(e.getValue(), defaults);
                if (!left.isEmpty()) failures.add("probe " + e.getKey() + ": brand-look colours left: " + left);
            }
            for (String look : List.of(Skins.PATCHBAY, Skins.SKIN + "Light", Skins.BITWIG, Skins.SKIN + "Probe")) {
                SwingUtilities.invokeAndWait(() -> { try {
                    Method match = PatchbayWindow.class.getDeclaredMethod("chooseMatchTheme", boolean.class);
                    match.setAccessible(true);
                    if (look.equals(Skins.BITWIG)) { match.invoke(win[0], true); return; }
                    if (look.endsWith("Probe")) match.invoke(win[0], false);
                    Method m = PatchbayWindow.class.getDeclaredMethod("chooseLook", String.class);
                    m.setAccessible(true);
                    m.invoke(win[0], look);
                } catch (Exception e) { throw new RuntimeException(e); } });
                if (look.equals(Skins.BITWIG)) {
                    // the Look menu is greyed out while Match my Bitwig theme is ticked, and lists no Match entry
                    String[] combo = {""};
                    SwingUtilities.invokeAndWait(() -> { try {
                        activate(win[0], "SETTINGS");
                        combo[0] = lookCombo(win[0]);
                    } catch (Exception e) { throw new RuntimeException(e); } });
                    if (!combo[0].equals("disabled:Original,Light,Probe")) failures.add("Look menu while matching: " + combo[0]);
                }
                Thread.sleep(1200);
                String name = look.equals(Skins.PATCHBAY) ? "patchbay" : look.equals(Skins.BITWIG) ? "bitwig-theme" : look.substring(Skins.SKIN.length()).toLowerCase(Locale.ROOT);
                Map<String, BufferedImage> live = shots(win[0], out, name + (look.endsWith("Probe") ? "-again" : ""));
                if (look.endsWith("Probe"))
                    for (String page : PAGES) {
                        double d = difference(started.get(page), live.get(page));
                        if (d > 0.002) failures.add("probe " + page + " after switching back differs from the start: " + String.format(Locale.ROOT, "%.2f%%", d * 100));
                    }
            }
        } finally {
            config.load();
            config.setLook(savedLook);
            config.setMatchTheme(savedMatch);
            config.save();
            Files.deleteIfExists(probeFile);
            if (savedThemeSettings != null) Files.write(themeSettings, savedThemeSettings);
            else Files.deleteIfExists(themeSettings);
        }
        if (!failures.isEmpty()) {
            failures.forEach(f -> System.out.println("SKINS_SMOKE_FAIL " + f));
            System.exit(1);
        }
        System.out.println("SKINS_SMOKE_OK");
        System.exit(0);
    }

    static void parseChecks() {
        Skins.Read r = Skins.parse("# comment\n! another\n// and another\n\nAccent_Text = #102030\nBACKGROUND: 405060 // trailing\n"
                + "accent-selected=#a0b0c0\nnot a key = #000000\nfault = red\nno separator here\n");
        Map<String, Color> want = Map.of("accent text", new Color(0x102030), "background", new Color(0x405060), "accent selected", new Color(0xA0B0C0));
        if (!r.palette().equals(want)) throw new AssertionError("parse: " + r.palette());
        if (r.notes().size() != 3) throw new AssertionError("parse notes: " + r.notes());
        if (!Skins.key("  Control   Hover ").equals("control hover")) throw new AssertionError("key");
    }

    /** Brand-look colours found in the image, with their counts; empty when there are none worth noting. */
    static String leftovers(BufferedImage img, Set<Integer> defaults) {
        Map<Integer, Integer> counts = new TreeMap<>();
        for (int y = 0; y < img.getHeight(); y++)
            for (int x = 0; x < img.getWidth(); x++) {
                int rgb = img.getRGB(x, y) & 0xFFFFFF;
                if (defaults.contains(rgb)) counts.merge(rgb, 1, Integer::sum);
            }
        StringBuilder s = new StringBuilder();
        // a few pixels can fall on a brand colour by chance where text is smoothed; a surface can't
        for (var e : counts.entrySet()) if (e.getValue() > 12) s.append(String.format("#%06X x%d ", e.getKey(), e.getValue()));
        return s.toString().strip();
    }

    /** The share of pixels that differ noticeably. */
    static double difference(BufferedImage x, BufferedImage y) {
        if (x.getWidth() != y.getWidth() || x.getHeight() != y.getHeight()) return 1;
        long diff = 0;
        for (int j = 0; j < x.getHeight(); j++)
            for (int i = 0; i < x.getWidth(); i++) {
                int p = x.getRGB(i, j), q = y.getRGB(i, j);
                int d = Math.abs((p >> 16 & 255) - (q >> 16 & 255)) + Math.abs((p >> 8 & 255) - (q >> 8 & 255)) + Math.abs((p & 255) - (q & 255));
                if (d > 24) diff++;
            }
        return diff / (double) (x.getWidth() * x.getHeight());
    }

    /** The Look menu on the Settings page: "enabled:" or "disabled:", then its entries. */
    static String lookCombo(PatchbayWindow w) throws Exception {
        java.lang.reflect.Field f = PatchbayWindow.class.getDeclaredField("settingsContent");
        f.setAccessible(true);
        java.util.ArrayDeque<java.awt.Component> todo = new java.util.ArrayDeque<>(List.of((java.awt.Component) f.get(w)));
        while (!todo.isEmpty()) {
            java.awt.Component c = todo.pop();
            if (c instanceof javax.swing.JComboBox<?> box && box.getItemCount() > 0 && box.getItemAt(0) instanceof Skins.Look) {
                List<String> items = new ArrayList<>();
                for (int i = 0; i < box.getItemCount(); i++) items.add(box.getItemAt(i).toString());
                return (box.isEnabled() ? "enabled:" : "disabled:") + String.join(",", items);
            }
            if (c instanceof java.awt.Container k) for (java.awt.Component child : k.getComponents()) todo.push(child);
        }
        return "missing";
    }

    static Map<String, BufferedImage> shots(PatchbayWindow w, Path out, String look) throws Exception {
        Map<String, BufferedImage> m = new LinkedHashMap<>();
        for (String page : PAGES) {
            SwingUtilities.invokeAndWait(() -> { try {
                Method close = PatchbayWindow.class.getDeclaredMethod("closeReader");
                close.setAccessible(true);
                close.invoke(w);
                switch (page) {
                    case "MODS-selected" -> { activate(w, "MODS"); select(w, "modsTable", PatchbayScreenshot.pickWithReadme(w)); }
                    case "READER" -> {
                        activate(w, "MODS");
                        select(w, "modsTable", PatchbayScreenshot.pickWithReadme(w));
                        Method open = PatchbayWindow.class.getDeclaredMethod("openReadme", PackageInventory.Entry.class);
                        open.setAccessible(true);
                        JTable t = (JTable) field(w, "modsTable");
                        Object model = t.getModel();
                        Method get = model.getClass().getDeclaredMethod("get", int.class);
                        get.setAccessible(true);
                        open.invoke(w, get.invoke(model, t.getSelectedRow()));
                    }
                    default -> { activate(w, page); ((JTable) field(w, "modsTable")).clearSelection(); }
                }
            } catch (Exception e) { throw new RuntimeException(e); } });
            Thread.sleep(700);
            BufferedImage img = render(frame(w));
            ImageIO.write(img, "png", out.resolve(look + "-" + page.toLowerCase(Locale.ROOT) + ".png").toFile());
            m.put(page, img);
        }
        return m;
    }
    static BufferedImage render(JFrame f) throws Exception {
        BufferedImage[] img = new BufferedImage[1];
        SwingUtilities.invokeAndWait(() -> {
            f.validate();
            Container c = f.getContentPane();
            img[0] = new BufferedImage(c.getWidth(), c.getHeight(), BufferedImage.TYPE_INT_RGB);
            Graphics2D g = img[0].createGraphics();
            c.paint(g);
            g.dispose();
        });
        return img[0];
    }
    static void select(PatchbayWindow w, String table, int row) throws Exception {
        JTable t = (JTable) field(w, table);
        if (t.getRowCount() > row) t.setRowSelectionInterval(row, row);
    }
    static void activate(PatchbayWindow w, String page) throws Exception { PatchbayScreenshot.activate(w, page); }
    static JFrame frame(PatchbayWindow w) throws Exception { return (JFrame) field(w, "frame"); }
    static Object field(Object o, String name) throws Exception { Field f = o.getClass().getDeclaredField(name); f.setAccessible(true); return f.get(o); }
}

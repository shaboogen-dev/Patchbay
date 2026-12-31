package bml.nitro.widget;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import bml.nitro.internal.FixtureDeclarations;
import bml.nitro.internal.PanelItemDeclarations;
import bml.nitro.internal.items.PanelItems;
import fixture.TestView;

/**
 * Offline check of custom views with the test-only view (fixture.TestView), as Framework: Shell hosts one, with no Bitwig
 * launch. Run with Framework: Nitro Devices' tests/WidgetTest.java for its recording surface (fixture.py does):
 * <ol>
 * <li>the declaration: {@code custom_views} read as Nitro Devices reads an enabled mod's (size, levels, roles and hints),
 * and bad declarations refused;</li>
 * <li>roles and levels: the view built by its factory, on a {@link ViewSource} as Framework: Shell supplies one: an assigned
 * role shows its parameter's name and text, an unassigned one "none"; a level the plug-in lacks (no input) is NaN;</li>
 * <li>the missing-view path: the registry gives no widget for a view no enabled mod offers (Framework: Shell then shows its
 * "missing" box), and never throws;</li>
 * <li>teardown: what the view listens to is released and the source closed; a source that throws doesn't stop the paint.</li>
 * </ol>
 *
 *   java -cp "out;<registrar helper.jar>;bitwig.jar;libs.jar" bml.nitro.widget.FixtureViewCheck panel-items.json
 *
 * Prints FIXTURE_VIEW_OK, or the failures and exits 1.
 */
public final class FixtureViewCheck {
    static int n, bad;

    static void ok(boolean c, String what) { n++; if (!c) { bad++; System.out.println("FAIL " + what); } }

    /** A plug-in as Framework: Shell supplies it: Amount on "Cutoff" at 0.5 ("50 %"), Switch unassigned, no input. */
    static final class Source implements ViewSource {
        final Map<String, Double> values = new HashMap<>(Map.of("Amount", 0.5));
        final List<String> listening = new ArrayList<>();
        boolean closed, throwing;
        public boolean has(String role) { check(); return values.containsKey(role); }
        public double normalized(String role) { check(); return values.getOrDefault(role, Double.NaN); }
        public String text(String role) { check(); return role.equals("Amount") ? "50 %" : null; }
        public String parameterName(String role) { check(); return role.equals("Amount") ? "Cutoff" : null; }
        public Runnable observe(String role, Runnable changed) { check(); listening.add(role); return () -> listening.remove(role); }
        public double level(String which, boolean peak) { check(); return which.equals("output") ? 0.5 : Double.NaN; }
        public void close() { closed = true; }
        void check() { if (throwing) throw new IllegalStateException("the plug-in went away"); }
    }

    public static void main(String[] a) throws Exception {
        Path descriptor = Path.of(a[0]);
        List<String> log = new ArrayList<>();

        // 1. the declaration
        List<PanelItemDeclarations.CustomView> views = FixtureDeclarations.read(descriptor, log::add);
        ok(views.size() == 1 && log.isEmpty(), "the fixture declares one custom view and reads cleanly: " + views + " " + log);
        if (!views.isEmpty()) {
            PanelItemDeclarations.CustomView v = views.get(0);
            ok(v.kind().equals("test-levels-roles") && v.label().equals("Test: levels and roles"), "kind and label: " + v);
            ok(v.width() == 96 && v.height() == 56, "its size, 96 x 56: " + v);
            ok(v.levels().equals(List.of("input", "output")), "levels input and output: " + v.levels());
            ok(v.roles().equals(List.of(new PanelItemDeclarations.Role("Amount", "continuous"), new PanelItemDeclarations.Role("Switch", "toggle"))),
               "roles Amount (continuous) then Switch (toggle): " + v.roles());
        }
        String[] refused = {
            "{\"custom_views\": [{\"kind\": \"v\", \"levels\": [\"sidechain\"]}]}",
            "{\"custom_views\": [{\"kind\": \"v\", \"roles\": [\"A\", \"A\"]}]}",
            "{\"custom_views\": [{\"kind\": \"v\", \"roles\": [{\"name\": \"A\", \"hint\": \"log\"}]}]}",
            "{\"custom_views\": [{\"label\": \"no kind\"}]}",
            "{\"custom_views\": {\"kind\": \"v\"}}" };
        for (String json : refused) {
            Path t = Files.createTempFile("fixture-views", ".json");
            Files.writeString(t, json);
            List<String> l = new ArrayList<>();
            List<PanelItemDeclarations.CustomView> got = FixtureDeclarations.read(t, l::add);
            ok(got.isEmpty() && l.size() == 1, "a bad declaration is refused whole and logged once: " + json + " -> " + got + " " + l);
            Files.delete(t);
        }

        // 2. roles and levels through the view
        Source s = new Source();
        CustomWidget w = (CustomWidget) ((WidgetItem) new TestView.Factory()).widget(null);   // as the registrar calls it
        ModuleContext ctx = new ModuleContext(s, Map.of("w", "96", "h", "56"), () -> { });
        w.attach(ctx);
        ok(ctx.isView() && ctx.has("Amount") && !ctx.has("Switch"), "Amount is assigned, Switch isn't");
        ok(ctx.normalized("Amount", -1) == 0.5 && ctx.normalized("Switch", -1) == -1, "an unassigned role reads as the fallback");
        ok(Double.isNaN(ctx.level("input")) && ctx.level("output") == 0.5, "no input level (NaN), output 0.5");
        ctx.observe("Amount", () -> { });
        ctx.observe("Switch", () -> { });
        ok(s.listening.size() == 2, "the view listens to its roles: " + s.listening);
        WidgetTest.Recorder r = new WidgetTest.Recorder();
        try {
            w.paint(new Canvas(r, 96, 56, 4));
        } catch (Throwable t) {
            ok(false, "the view's paint throws: " + t);
        }
        ok(r.ops.contains("text Amount: Cutoff 50 %"), "Amount shows its parameter's name and text: " + texts(r));
        ok(r.ops.contains("text Switch: none"), "an unassigned role shows none: " + texts(r));
        ok(r.ops.contains("text -") && r.ops.contains("text Out"), "no input shows -, the output shows Out: " + texts(r));

        // 3. the missing-view path
        Object missing = null;
        try {
            missing = PanelItems.view("test-levels-roles", Map.of(), s, null);
        } catch (Throwable t) {
            ok(false, "the registry throws for a view no enabled mod offers: " + t);
        }
        ok(missing == null, "no widget for a view no enabled mod offers (Framework: Shell shows it as missing)");

        // 4. teardown, and a source that throws
        ctx.dispose();
        ok(s.listening.isEmpty() && s.closed, "teardown releases what the view listens to and closes the source: " + s.listening + " closed=" + s.closed);
        Source gone = new Source();
        gone.throwing = true;
        CustomWidget w2 = (CustomWidget) ((WidgetItem) new TestView.Factory()).widget(null);
        w2.attach(new ModuleContext(gone, Map.of(), () -> { }));
        WidgetTest.Recorder r2 = new WidgetTest.Recorder();
        try {
            w2.paint(new Canvas(r2, 96, 56, 4));
            ok(r2.ops.contains("text Amount: none"), "a source that throws reads as unassigned: " + texts(r2));
        } catch (Throwable t) {
            ok(false, "a source that throws stops the paint: " + t);
        }

        System.out.println(bad == 0 ? "FIXTURE_VIEW_OK " + n + " checks" : "FIXTURE_VIEW_FAIL " + bad + " of " + n);
        System.exit(bad == 0 ? 0 : 1);
    }

    static List<String> texts(WidgetTest.Recorder r) {
        List<String> out = new ArrayList<>();
        for (String o : r.ops) if (o.startsWith("text ")) out.add(o);
        return out;
    }
}

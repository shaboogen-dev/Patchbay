import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import bml.nitro.widget.Canvas;
import bml.nitro.widget.CustomWidget;

/**
 * Offline test of a widget's drag by the real route: Bitwig 6.1.4's own mouse events into the handler the framework gives
 * Bitwig (HostBridge), in the order Bitwig's window sends them (dpl): the press, the moves, each button let go, and the end
 * (UNj), which the window calls when no button is down (from drX.cfM(dJI)) or when it breaks the drag off. Each press that
 * returned a Drag must get exactly one release or cancel. In the default package, as Bitwig's classes are.
 *
 *   javac -cp "helper.jar;bitwig614.jar;libs614.jar" -d out tests/DragRouteTest.java
 *   java -cp "out;helper.jar;bitwig614.jar;libs614.jar" DragRouteTest
 *
 * Prints DRAG_ROUTE_OK, or the failures and exits 1.
 */
public final class DragRouteTest {
    static int n, bad;
    static void ok(boolean c, String w) { n++; if (!c) { bad++; System.out.println("FAIL " + w); } }

    static final eoV KEYS = eoV.MRY(0);                                  // no modifier keys
    /** Bitwig's events at a point of the widget; {@code held}: the buttons down after it (epa.cfM none, epa.MRY the left one). */
    static dJH down(double x, double y, eoW b) { return new dJH(null, null, 0, KEYS, false, epa.MRY, x, y, x, y, x, y, 0, 0, b, 1, false, false, 1); }
    static dJM move(double x, double y) { return new dJM(null, null, 0, KEYS, false, epa.MRY, x, y, x, y, x, y, 0, 0, false, false, 1); }
    static dJI up(double x, double y, eoW b, epa held) { return new dJI(null, null, 0, KEYS, false, held, x, y, x, y, x, y, 0, 0, b, 1, false, false, 1); }

    static final List<String> seen = new ArrayList<>(), logged = new ArrayList<>();

    /** What the test's widget does besides noting its calls. */
    static Runnable onPress = () -> { }, onRelease = () -> { }, onCancel = () -> { };

    static CustomWidget widget() {
        return new CustomWidget() {
            @Override public void paint(Canvas g) { }
            @Override public Drag press(Pointer p) {
                seen.add("press" + p.clicks()); onPress.run();
                return new Drag() {
                    @Override public void move(double x, double y) { seen.add("move" + (int) x); }
                    @Override public void release(double x, double y) { seen.add("release" + (int) x); onRelease.run(); }
                    @Override public void cancel() { seen.add("cancel"); onCancel.run(); }
                };
            }
        };
    }

    static Object bridge(CustomWidget w) throws Exception {
        for (Constructor<?> c : Class.forName("bml.nitro.widget.HostBridge").getDeclaredConstructors()) if (c.getParameterTypes()[2] == List.class) {
            c.setAccessible(true);
            return c.newInstance(w, Map.of(), List.of(), (Runnable) () -> { }, (Consumer<String>) logged::add);
        }
        throw new IllegalStateException("no bridge");
    }

    static drX press(Object bridge, int clicks) throws Exception {
        Method m = bridge.getClass().getDeclaredMethod("press", eoW.class, double.class, double.class, eoV.class, int.class);
        m.setAccessible(true);
        return (drX) m.invoke(bridge, eoW.cfM, 10.0, 5.0, KEYS, clicks);
    }

    /** The window ending the drag (dpl.cfM(boolean)). */
    static void end(drX h) { try { Method m = drX.class.getDeclaredMethod("UNj"); m.setAccessible(true); m.invoke(h); } catch (ReflectiveOperationException e) { throw new RuntimeException(e); } }

    /** The last button let go: drX.cfM(dJI) asks Bitwig's application for the window to end the drag; there is none here, so the test does it. */
    static void let(drX h, double x) { try { h.cfM(up(x, 5, eoW.cfM, epa.cfM)); } catch (NullPointerException e) { } end(h); }

    static void is(String what, String... want) { ok(seen.equals(List.of(want)), what + ": " + seen); seen.clear(); }

    public static void main(String[] a) throws Exception {
        ok(down(1, 1, eoW.cfM).toString().startsWith("MouseButtonPressedEvent") && up(1, 1, eoW.cfM, epa.cfM).toString().startsWith("MouseButtonReleasedEvent"), "dJH is the press and dJI the release");
        Object b = bridge(widget());
        press(b, 0); is("hovering asks for a handler and presses nothing");
        drX h = press(b, 0); h.cfM(down(10, 5, eoW.cfM)); is("the press alone", "press1"); let(h, 10); is("let go without moving", "release10");
        h = press(b, 0); h.cfM(down(10, 5, eoW.cfM)); h.cfM(move(20, 5)); h.cfM(move(30, 5)); let(h, 30); is("a drag", "press1", "move20", "move30", "release30");
        h = press(b, 0); h.cfM(down(10, 5, eoW.cfM)); h.cfM(move(-500, 5)); let(h, 900); is("out of the widget", "press1", "move-500", "release900");
        h = press(b, 0); h.cfM(down(10, 5, eoW.cfM)); h.cfM(move(20, 5)); end(h); is("broken off", "press1", "move20", "cancel");
        h = press(b, 0); h.cfM(down(10, 5, eoW.cfM)); end(h); is("broken off before a move", "press1", "cancel");
        h = press(b, 0); end(h); is("ended before its press came: the widget never knew");
        h = press(b, 0); h.cfM(down(10, 5, eoW.cfM)); h.cfM(move(20, 5)); h.cfM(down(20, 5, eoW.Hnt)); h.cfM(up(20, 5, eoW.Hnt, epa.MRY)); h.cfM(move(30, 5)); let(h, 30);
        is("another button pressed and let go meanwhile", "press1", "move20", "move30", "release30");
        h = press(b, 0); h.cfM(down(10, 5, eoW.cfM)); let(h, 10); h = press(b, 1); h.cfM(down(10, 5, eoW.cfM)); let(h, 10);
        is("a double-click", "press1", "release10", "press2", "release10");
        h.cfM(move(40, 5)); is("nothing after the end");

        drX[] now = { press(b, 0) }; onPress = () -> end(now[0]); now[0].cfM(down(10, 5, eoW.cfM)); onPress = () -> { };
        is("broken off by what the press did (a browser opening)", "press1", "cancel");
        now[0] = press(b, 0); onRelease = () -> end(now[0]); now[0].cfM(down(10, 5, eoW.cfM)); try { now[0].cfM(up(10, 5, eoW.cfM, epa.cfM)); } catch (NullPointerException e) { } onRelease = () -> { };
        is("ended by what the release did", "press1", "release10");
        ok(logged.isEmpty(), "nothing logged: " + logged);
        onRelease = onCancel = () -> { throw new IllegalStateException("broken"); };
        h = press(b, 0); h.cfM(down(10, 5, eoW.cfM)); let(h, 10); is("a release that throws is still the end", "press1", "release10");
        h = press(b, 0); h.cfM(down(10, 5, eoW.cfM)); end(h); is("a cancel that throws", "press1", "cancel");
        ok(logged.size() == 2 && logged.get(0).contains("release failed") && logged.get(1).contains("cancel failed"), "both are logged: " + logged);
        System.out.println(bad == 0 ? "DRAG_ROUTE_OK " + n : "DRAG_ROUTE_FAIL " + bad);
        Runtime.getRuntime().halt(bad == 0 ? 0 : 1);
    }
}

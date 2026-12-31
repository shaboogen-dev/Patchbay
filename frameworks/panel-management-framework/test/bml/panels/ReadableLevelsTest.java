package bml.panels;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Readable text keeps the levels of text apart: on every surface of every theme given, active text stays stronger than
 * dimmed text, and dimmed stronger than disabled; what is already dimmed on a dark panel isn't touched. Each theme is
 * tested as it is, and its darker surfaces turned light twice: with its text turned dark, and with its light text left on it.
 * Arguments: a theme's colours per file, as .bte text ("Name: #RRGGBBAA") or Bitwig's own list ("Name": "#RRGGBBAA").
 */
public final class ReadableLevelsTest {
    private static final List<String> SURFACES = List.of("Window background", "Grey 0", "Grey 1", "Grey 2", "Grey 3", "Grey 4", "Grey 5", "Grey 6",
            "Popup insert", "Selected Dashboard Tree", "Menu background", "Field background", "Slider background", "List Item Background",
            "Tree Item Background", "Dark tree background (selected)", "Dark tree background (standby selected)", "Notification Background",
            "Tooltip Background", "Display Background", "Device Header", "Device Header (selected)", "Progress background");
    private static final List<String> LEVELS = List.of("Light Text", "Subtle Light Text", "Subtler Light Text"); // active, dimmed, disabled
    private static int checks, failed;

    public static void main(String[] files) throws Exception {
        for (String file : files) {
            Map<String, Integer> theme = read(Path.of(file));
            String name = Path.of(file).getFileName().toString();
            for (String level : LEVELS) check(theme.containsKey(level), name + " has no " + level);
            if (!theme.keySet().containsAll(LEVELS)) continue;
            double[] closest = {99, 99};
            int surfaces = 0, dark = 0;
            for (String surface : SURFACES) {
                Integer c = theme.get(surface);
                if (c == null || c >>> 24 != 255) continue;
                surfaces++;
                if (ReadableText.dark(c, ReadableText.luminance(c))) dark++;
                int[] text = LEVELS.stream().mapToInt(theme::get).toArray(), black = new int[3];
                for (int i = 0; i < 3; i++) black[i] = text[i] & 0xFF000000 | ~text[i] & 0xFFFFFF;
                levels(name + ", " + surface, text, c, closest);
                if (ReadableText.luminance(lightened(c)) <= ReadableText.luminance(c)) continue; // light already
                levels(name + " light, " + surface, black, lightened(c), closest);
                levels(name + " light with light text, " + surface, text, lightened(c), closest);
            }
            check(surfaces > 0, name + " has no surfaces");
            System.out.printf("%s: %d surfaces (%d dark panels); least active over dimmed %.2f, dimmed over disabled %.2f%n", name, surfaces, dark, closest[0], closest[1]);
        }
        arctic();
        order();
        System.out.println((failed == 0 ? "READABLE_LEVELS_TEST_PASS " : "READABLE_LEVELS_TEST_FAIL " + failed + " of ") + checks + " checks");
        Runtime.getRuntime().halt(failed == 0 ? 0 : 1);
    }

    /** Active, dimmed and disabled text on a surface. */
    private static void levels(String where, int[] text, int back, double[] closest) {
        double behind = ReadableText.luminance(back);
        double[] was = new double[3], now = new double[3];
        for (int i = 0; i < 3; i++) {
            int drawn = ReadableText.adjust(text[i], back, ReadableText.TEXT);
            was[i] = strength(text[i], back);
            now[i] = strength(drawn, back);
            if (ReadableText.dark(back, behind) && ReadableText.grey(text[i]) && (ReadableText.neutral(back) || was[i] >= ReadableText.SEEN && ReadableText.luminance(ReadableText.over(text[i], back)) >= behind)) check(drawn == text[i], where + ": level " + i + " is left alone");
            else check(now[i] >= ReadableText.TEXT - 0.02, where + ": level " + i + " is readable, " + now[i]);
            check(drawn == text[i] || now[i] >= was[i] - 0.001, where + ": level " + i + " doesn't get weaker");
        }
        for (int i = 0; i < 2; i++) {
            if (was[i] < was[i + 1] * 1.05) continue; // the theme itself doesn't tell them apart here
            check(now[i] > now[i + 1] * 1.02, String.format("%s: level %d (%.2f, was %.2f) over level %d (%.2f, was %.2f)", where, i, now[i], was[i], i + 1, now[i + 1], was[i + 1]));
            closest[i] = Math.min(closest[i], now[i] / now[i + 1]);
        }
        check(now[0] >= ReadableText.TEXT - 0.02, where + ": active text is readable, " + now[0]);
    }

    /** The Settings header in Arctic: the pages that aren't shown stay as dimmed as Bitwig draws them. */
    private static void arctic() {
        check(ReadableText.adjust(0xFF909495, 0xFF1F2E34, ReadableText.TEXT) == 0xFF909495, "dimmed page names on Arctic's header");
        check(ReadableText.adjust(0x80F5F5F5, 0xFF1F2E34, ReadableText.TEXT) == 0x80F5F5F5, "and as a see-through colour");
        check(strength(ReadableText.adjust(0xFF000000, 0xFF1F2E34, ReadableText.TEXT), 0xFF1F2E34) >= ReadableText.TEXT, "black on Arctic's header becomes readable");
        check(strength(ReadableText.adjust(0xFF4A4A4A, 0xFF1F2E34, ReadableText.TEXT), 0xFF1F2E34) >= ReadableText.TEXT, "and dark grey");
        check(ReadableText.adjust(0xFFFFFFFF, 0xFFFFD000, ReadableText.TEXT) == 0xFF111111, "white on a bright highlight becomes black");
        check(ReadableText.adjust(0xFF000000, 0xFF6A1B9A, ReadableText.TEXT) == 0xFFFFFFFF, "black on a dark highlight becomes white");
    }

    /** Any two greys on the same side of any surface: the stronger is never drawn weaker than the other. */
    private static void order() {
        Random r = new Random(11);
        for (int i = 0; i < 200_000; i++) {
            int back = 0xFF000000 | (i % 3 == 0 ? r.nextInt(256) * 0x010101 : r.nextInt(1 << 24)), a = r.nextInt(256) * 0x010101 | 0xFF000000, b = r.nextInt(256) * 0x010101 | 0xFF000000;
            double l = ReadableText.luminance(back), la = ReadableText.luminance(a), lb = ReadableText.luminance(b);
            if (la > l != lb > l || strength(a, back) < strength(b, back)) continue;
            if (ReadableText.dark(back, l) && !ReadableText.neutral(back) && strength(b, back) < ReadableText.SEEN) continue; // not a level of text there
            double needed = i % 2 == 0 ? ReadableText.TEXT : ReadableText.ICON;
            double na = strength(ReadableText.adjust(a, back, needed), back), nb = strength(ReadableText.adjust(b, back, needed), back);
            check(na >= nb - 0.001, String.format("on %06X: %06X (%.3f) over %06X (%.3f)", back & 0xFFFFFF, a & 0xFFFFFF, na, b & 0xFFFFFF, nb));
            if (!ReadableText.dark(back, l)) check(na >= needed - 0.02, String.format("on %06X: %06X is readable, %.3f", back & 0xFFFFFF, a & 0xFFFFFF, na));
        }
    }

    private static double strength(int text, int back) {
        return ReadableText.ratio(ReadableText.luminance(ReadableText.over(text, back)), ReadableText.luminance(back));
    }

    /** A surface with its lightness turned over, its tint kept. */
    private static int lightened(int c) {
        int r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255, up = 255 - Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b));
        return 0xFF000000 | r + up << 16 | g + up << 8 | b + up;
    }

    private static Map<String, Integer> read(Path file) throws Exception {
        Map<String, Integer> theme = new LinkedHashMap<>();
        Matcher m = Pattern.compile("(?m)^\\s*\"?([^\":/]+?)\"?\\s*:\\s*\"?#([0-9A-Fa-f]{8}|[0-9A-Fa-f]{6})\\b").matcher(Files.readString(file));
        while (m.find()) {
            String hex = m.group(2);
            long v = Long.parseLong(hex, 16);
            theme.put(m.group(1), (int) (hex.length() == 8 ? v >>> 8 | v << 24 : v | 0xFF000000L));
        }
        return theme;
    }

    private static void check(boolean ok, String what) {
        checks++;
        if (!ok && ++failed <= 25) System.out.println("FAIL " + what);
    }
}

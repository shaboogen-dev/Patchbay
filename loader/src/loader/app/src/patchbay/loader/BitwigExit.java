package patchbay.loader;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Tells how Bitwig's program ended once its process is gone: closed normally, or died (a crash
 * or a forced quit). Patchbay isn't Bitwig's parent, so there is no exit code; the evidence is
 * what Bitwig leaves on every platform:
 * <ul>
 * <li>its own log, {@code BitwigStudio.log} (the run before is {@code BitwigStudio-previous-run.log}),
 *     found by its first timestamp. A normal close writes "Application event loop has finished";
 *     a crash Bitwig catches writes "Application crashing in subsystem ..." and exits;</li>
 * <li>the JVM's fatal-error file, named by {@code -XX:ErrorFile=} on the log's "Java arguments:"
 *     line, written during the run.</li>
 * </ul>
 * A log of the run that has neither line means Bitwig stopped without closing: it was forced to
 * quit, or died before it could say so. Audio engine crashes are not covered (Bitwig survives them).
 */
final class BitwigExit {
    enum Kind { NORMAL, CRASH, UNKNOWN }
    /** {@code line} is the line for Patchbay's log; {@code summary} is the short form for a session's note. */
    record Result(Kind kind, String summary, String line) {}

    static final String NORMAL_LINE = "Application event loop has finished";
    static final String CRASH_LINE = "Application crashing in subsystem";
    static final String LOG = "BitwigStudio.log", PREVIOUS_LOG = "BitwigStudio-previous-run.log";
    static final String JVM_CRASH_FILE = "bitwig-studio-jvm-crash.log";
    /** How far a run's first log line may be from the process start (or launch) Patchbay recorded. */
    static final Duration MATCH = Duration.ofMinutes(2);
    private static final Pattern STAMP = Pattern.compile("^\\[(\\d{4})-(\\d{1,2})-(\\d{1,2}) (\\d{1,2}):(\\d{1,2}):(\\d{1,2})\\.(\\d{1,3})");

    private BitwigExit() {}

    /** Where Bitwig writes its log, per platform (as BitwigStudioMain picks it with no --log-dir). */
    static Path logDir() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        Path home = Paths.get(System.getProperty("user.home", "."));
        if (os.contains("win")) {
            String local = System.getenv("LOCALAPPDATA");
            Path base = local == null || local.isBlank() ? home.resolve("AppData").resolve("Local") : Paths.get(local);
            return base.resolve("Bitwig Studio");
        }
        if (os.startsWith("mac")) return home.resolve("Library").resolve("Logs").resolve("Bitwig");
        return home.resolve(".BitwigStudio").resolve("log");
    }

    /** {@code started}: when Bitwig's process started (else when it was seen running); null if unknown. */
    static Result classify(Instant started) {
        return classify(logDir(), started, ZoneId.systemDefault());
    }

    static Result classify(Path logDir, Instant started, ZoneId zone) {
        if (started == null)
            return unknown("Patchbay has no start time for this Bitwig, so its log can't be matched to it");
        Path log = null;
        long best = Long.MAX_VALUE;
        for (String name : List.of(LOG, PREVIOUS_LOG)) {
            Path p = logDir.resolve(name);
            Instant first = firstStamp(p, zone);
            if (first == null) continue;
            long off = Math.abs(Duration.between(started, first).toMillis());
            if (off <= MATCH.toMillis() && off < best) { best = off; log = p; }
        }
        if (log == null)
            return unknown("no Bitwig log in " + logDir + " starts near " + started.atZone(zone).toLocalDateTime().withNano(0)
                    + " (Bitwig may have been started again since)");
        String crash = null, errorFile = null;
        boolean normal = false;
        try (BufferedReader r = Files.newBufferedReader(log, StandardCharsets.ISO_8859_1)) {
            for (String line; (line = r.readLine()) != null; ) {
                if (crash == null) {
                    int at = line.indexOf(CRASH_LINE);
                    if (at >= 0) crash = clip(line.substring(at + CRASH_LINE.length()).trim());
                }
                if (!normal && line.contains(NORMAL_LINE)) normal = true;
                if (errorFile == null && line.startsWith("Java arguments:")) errorFile = errorFileOption(line);
            }
        } catch (IOException ex) {
            return unknown("Bitwig's log " + log + " can't be read: " + ex.getMessage());
        }
        if (crash != null)
            return crash("Bitwig reported a crash" + (crash.isEmpty() ? "" : " in its " + crash + " subsystem")
                    + "; Bitwig's crash report has the details");
        Path jvm = logDir.resolve(JVM_CRASH_FILE);
        try { if (errorFile != null) jvm = Paths.get(errorFile); } catch (InvalidPathException keepDefault) {}
        if (writtenSince(jvm, started))
            return crash("Bitwig's Java runtime hit a fatal error; see " + jvm);
        if (normal)
            return new Result(Kind.NORMAL, "Bitwig closed normally",
                    "Bitwig exit: closed normally (" + log.getFileName() + " reached \"" + NORMAL_LINE + "\").");
        return crash("Bitwig ended without closing: " + log.getFileName()
                + " stops before Bitwig's shutdown lines (forced to quit, or died before it could report a crash)");
    }

    private static Result crash(String why) {
        return new Result(Kind.CRASH, "Bitwig crashed or was forced to quit: " + why, "Bitwig exit: CRASH - " + why + ".");
    }

    private static Result unknown(String why) {
        return new Result(Kind.UNKNOWN, "how Bitwig closed couldn't be told", "Bitwig exit: not known - " + why + ".");
    }

    private static String clip(String s) {
        s = s.replaceAll("[^\\x20-\\x7E]", "");
        return s.length() > 80 ? s.substring(0, 80) + "..." : s;
    }

    /** The first timestamp among a log's opening lines, in the given zone; null when there is none.
     *  Bitwig's first lines may leave the fields unpadded ("[2026-11-25 8:40:6.821 info]"). */
    static Instant firstStamp(Path log, ZoneId zone) {
        if (!Files.isRegularFile(log)) return null;
        try (BufferedReader r = Files.newBufferedReader(log, StandardCharsets.ISO_8859_1)) {
            String line;
            for (int i = 0; i < 40 && (line = r.readLine()) != null; i++) {
                Matcher m = STAMP.matcher(line);
                if (!m.find()) continue;
                return LocalDateTime.of(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)),
                        Integer.parseInt(m.group(4)), Integer.parseInt(m.group(5)), Integer.parseInt(m.group(6)),
                        Integer.parseInt(m.group(7)) * 1_000_000).atZone(zone).toInstant();
            }
        } catch (IOException | RuntimeException unreadable) {
            return null;
        }
        return null;
    }

    /** The value of -XX:ErrorFile= on Bitwig's "Java arguments:" line, quoted or not. */
    static String errorFileOption(String line) {
        String key = "-XX:ErrorFile=";
        int at = line.indexOf(key);
        if (at < 0) return null;
        int from = at + key.length();
        boolean quoted = at > 0 && line.charAt(at - 1) == '"';
        int end = quoted ? line.indexOf('"', from) : line.indexOf(' ', from);
        String v = (end < 0 ? line.substring(from) : line.substring(from, end)).trim();
        return v.isEmpty() || v.contains("%") ? null : v;
    }

    private static boolean writtenSince(Path file, Instant started) {
        try {
            if (!Files.isRegularFile(file)) return false;
            Instant t = Files.getLastModifiedTime(file).toInstant();
            return !t.isBefore(started.minusSeconds(5));
        } catch (IOException | InvalidPathException ex) {
            return false;
        }
    }
}

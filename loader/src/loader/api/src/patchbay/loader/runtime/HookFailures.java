package patchbay.loader.runtime;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

import bml.api.Bml;

/**
 * Patchbay's own runtime, not mod API: what a hook's guard calls when the mod's hook method throws.
 *
 * <p>The preparer routes every hook call through a small guard method it adds to the patched Bitwig
 * class: {@code try { return hook(...); } catch (Throwable t) { HookFailures.failed(...); fallback }}.
 * The fallback is what Bitwig would have done without the hook (return, the original return value,
 * or Bitwig's original call), so a mod's exception never reaches Bitwig's own code.
 *
 * <p>Each distinct failure (the mod, the hook, the exception's class and where it was thrown) is
 * logged once, with its stack trace, through the mod's log ({@code [mod-id]} on standard error,
 * which Bitwig writes to its BitwigStudio.log, and the session's mod log). Repeats are counted and
 * noted at 10, 100, 1000 ... times, so a hook that throws on every repaint doesn't flood the log.
 */
public final class HookFailures {
    /** Distinct failures remembered; past this, failures of one hook share one entry. */
    private static final int MAX_KEYS = 2048;
    private static final ConcurrentHashMap<String, AtomicLong> SEEN = new ConcurrentHashMap<>();
    /** Hooks whose throwing hint has been logged: once per hook. */
    private static final java.util.Set<String> HINTED = ConcurrentHashMap.newKeySet();

    private HookFailures() {
    }

    /**
     * Records that hook {@code hookId} of mod {@code modId} threw {@code t}; {@code outcome} says what
     * Bitwig does instead. A {@link VirtualMachineError} (out of memory, stack overflow) isn't the
     * mod's to contain: it is thrown on, after being noted.
     */
    public static void failed(String modId, String hookId, String outcome, Throwable t) {
        failed(modId, hookId, outcome, "", t);
    }

    /**
     * As {@link #failed(String, String, String, Throwable)}, with {@code hint} ("" for none) added to the
     * first line logged for the hook: for a hook that could have stopped Bitwig by declaring
     * {@code @Hook(throwing = ...)} but didn't, so its exception was caught.
     */
    public static void failed(String modId, String hookId, String outcome, String hint, Throwable t) {
        try {
            if (hint != null && !hint.isEmpty() && HINTED.add(modId + "\u0000" + hookId)) outcome = outcome + ". " + hint;
            String key = modId + "\u0000" + hookId + "\u0000" + t.getClass().getName() + "\u0000" + where(t);
            if (SEEN.size() >= MAX_KEYS && !SEEN.containsKey(key)) key = modId + "\u0000" + hookId;
            long n = SEEN.computeIfAbsent(key, k -> new AtomicLong()).incrementAndGet();
            Bml.Mod mod = Bml.mod(modId);
            if (n == 1) {
                mod.log("hook " + hookId + " threw " + t + ". " + outcome
                        + ". Patchbay logs this error once; repeats are counted.", t);
            } else if (powerOfTen(n)) {
                mod.log("hook " + hookId + " has thrown " + t.getClass().getName() + " " + n + " times. " + outcome + ".");
            }
        } catch (Throwable ignored) {
            // reporting must never be what breaks Bitwig
        }
        if (t instanceof VirtualMachineError e) throw e;
    }

    /**
     * Records that hook {@code hookId} of mod {@code modId} threw {@code t}, a type it declares in
     * {@code @Hook(throwing = ...)}; the guard then throws it on to Bitwig. Logged once per hook and
     * exception class, with repeats counted like failures.
     */
    public static void vetoed(String modId, String hookId, Throwable t) {
        try {
            String key = "veto\u0000" + modId + "\u0000" + hookId + "\u0000" + t.getClass().getName();
            if (SEEN.size() >= MAX_KEYS && !SEEN.containsKey(key)) key = "veto\u0000" + modId + "\u0000" + hookId;
            long n = SEEN.computeIfAbsent(key, k -> new AtomicLong()).incrementAndGet();
            Bml.Mod mod = Bml.mod(modId);
            if (n == 1) {
                mod.log("hook " + hookId + " stopped Bitwig with " + t + " (declared in throwing), passed on to Bitwig."
                        + " Patchbay logs this once; repeats are counted.");
            } else if (powerOfTen(n)) {
                mod.log("hook " + hookId + " has stopped Bitwig with " + t.getClass().getName() + " " + n + " times.");
            }
        } catch (Throwable ignored) {
            // reporting must never be what breaks Bitwig
        }
    }

    private static String where(Throwable t) {
        StackTraceElement[] s = t.getStackTrace();
        return s.length == 0 ? "" : s[0].toString();
    }

    private static boolean powerOfTen(long n) {
        if (n < 10) return false;
        while (n % 10 == 0) n /= 10;
        return n == 1;
    }
}

package bml.inspector.internal;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;

import bitwig.obf.dAd; // a toggle widget (the minimise arrow)
import bitwig.obf.dXD; // Bitwig's title + accessory header row
import bitwig.obf.dnF; // a block header (a framed widget)
import bitwig.obf.dvW; // a widget's base: children and visibility
import bitwig.obf.dve; // a widget
import bml.api.Bml;
import bml.api.Settings;
import bml.inspector.BuiltBlock;
import bml.inspector.Context;

/**
 * The framework's option "Minimise blocks" (Settings > Mods > Inspector), off by default: Bitwig's own fold arrow beside
 * the title of every mod's block and of Bitwig's blocks named below. Clicking it hides or shows the block's body; the
 * header stays. Whether a block is minimised is kept until Bitwig is closed. Formerly the mod Inspector: Minimise Blocks
 * (inspector-minimise-blocks). Not part of the API.
 */
final class Minimise {
    /** The retired mod this option replaces. */
    static final String RETIRED_MOD = "inspector-minimise-blocks";

    private static final Settings STORE = Registry.LOG.settings();
    private static final String KEY = "minimise_blocks";

    /**
     * Bitwig's blocks that get an arrow, by their (lower-case) title. Bitwig's block builder is only given a title, so
     * the title is what identifies a block.
     */
    private static final Set<String> BITWIG_BLOCKS = Set.of(
            "instrument track", "audio track", "fx track", "hybrid track",
            "arranger clip", "launcher clip", "slot", "scene",
            "note", "operators", "expressions", "device", "module", "modulator", "cue marker");

    /** A count in brackets at the end of a title, as in "NOTES (8)". */
    private static final Pattern COUNT = Pattern.compile("\\s*\\(\\d+\\)$");

    /** Whether each block is minimised, per block and context; kept for the session. */
    private static final Map<String, AtomicBoolean> COLLAPSED = new ConcurrentHashMap<>();
    private static final Set<String> REPORTED = ConcurrentHashMap.newKeySet();

    private static volatile boolean on = start();

    private Minimise() {
    }

    /**
     * The option's value at start. Until the user sets it, it follows the retired mod: on if Inspector: Minimise Blocks
     * is ticked (its registration with this framework is listed, which the loader does only for ticked mods), so its
     * users keep their arrows; else off, Bitwig's own Inspector.
     */
    private static boolean start() {
        if (STORE.get(KEY, null) != null) return STORE.getBoolean(KEY, false);
        boolean ticked = false;
        try {
            for (Bml.Registration reg : Bml.registrations(Registry.FRAMEWORK)) {
                if (RETIRED_MOD.equals(reg.modId())) ticked = true;
            }
        } catch (Throwable t) {
            Registry.LOG.log("minimise blocks: could not tell whether Inspector: Minimise Blocks is ticked; the option starts off", t);
            return false;
        }
        if (ticked) {
            STORE.putBoolean(KEY, true);
            Registry.LOG.log("minimise blocks: Inspector: Minimise Blocks is ticked, so the option starts on; that mod is retired and does nothing now: untick it");
        } else {
            Registry.LOG.log("minimise blocks: Inspector: Minimise Blocks isn't ticked; the option is off (Bitwig's own Inspector)");
        }
        return ticked;
    }

    /** Settings > Mods > Inspector: "Minimise blocks". */
    static boolean on() {
        return on;
    }

    /**
     * Applies at once to every block that has an arrow (off: the arrow is hidden and the body shown; on: the arrow is back
     * and the block as the user left it), and to blocks Bitwig builds from now on. A block built while the option was off
     * gets its arrow when Bitwig next builds it.
     */
    static void setOn(Boolean value) {
        boolean next = value != null && value;
        if (next == on) return;
        on = next;
        STORE.putBoolean(KEY, next);
        synchronized (LIVE) {
            LIVE.removeIf(live -> !live.apply(next));
        }
    }

    /** A block was built: give it the arrow, while the option is on. */
    static void built(BuiltBlock block) {
        if (!on || !(block.widget() instanceof dvW group)) return;
        Context context = block.context();
        String where = context == null ? "other" : context.id();
        String key;
        if (block.bitwigBlock()) {
            String title = kind(block.title());
            if (title == null) return;
            // Bitwig's instrument track block has this shape for one track; other shapes are left alone.
            if (title.equals("instrument track") && group.jm_().size() != 6) return;
            key = "bitwig|" + where + "|" + title;
        } else {
            key = "mod|" + block.modId() + "/" + block.blockId() + "|" + where;
        }
        try {
            install(group, COLLAPSED.computeIfAbsent(key, k -> new AtomicBoolean(false)));
        } catch (Throwable t) {
            if (REPORTED.add(key)) Registry.LOG.log("minimise arrow for " + key + " failed; the block is shown without one", t);
        }
    }

    /**
     * Which of Bitwig's blocks a title names, or null. Bitwig titles a panel's main block with the selection's live
     * text: "NOTE" for one note, "NOTES (8)" for eight. So a count in brackets is dropped and a plural matched to its
     * singular, and the block keeps its arrow and its state however many are selected when the panel is built.
     */
    static String kind(String title) {
        if (title == null) return null;
        String t = COUNT.matcher(title.toLowerCase(Locale.ROOT).trim()).replaceFirst("");
        if (BITWIG_BLOCKS.contains(t)) return t;
        if (t.endsWith("s") && BITWIG_BLOCKS.contains(t.substring(0, t.length() - 1))) return t.substring(0, t.length() - 1);
        return null;
    }

    /**
     * Puts the arrow beside the block's title: the header (the block's first child) is replaced by Bitwig's title +
     * accessory row holding the arrow and the header, and the arrow hides the rest of the block. Blocks of another
     * shape are left alone.
     */
    private static void install(dvW group, AtomicBoolean collapsed) {
        List<?> contents = group.jm_(); // the children
        int count = contents.size();
        if (count < 2 || count > 24) return;
        if (!(contents.get(0) instanceof dve header) || header.getClass() != dnF.class) return;
        List<dve> body = new ArrayList<>();
        for (Object child : contents.subList(1, count)) {
            if (!(child instanceof dve widget)) return;
            body.add(widget);
        }
        dAd arrow = Arrow.create(!collapsed.get(), expanded -> {
            for (dve widget : body) widget.t_(expanded); // shown or hidden
            collapsed.set(!expanded);
            return true;
        });
        dve row = null;
        boolean removed = false;
        try {
            group.MJ(header); // remove
            removed = true;
            row = dXD.cfM(new dve[]{arrow, header}); // the title + accessory row
            group.IwV(row, 0); // insert at
        } catch (RuntimeException e) {
            if (row != null) group.MJ(row);
            if (removed) group.IwV(header, 0);
            throw e;
        }
        if (collapsed.get()) {
            for (dve widget : body) widget.t_(false);
        }
        synchronized (LIVE) {
            LIVE.removeIf(live -> live.arrow.get() == null);
            LIVE.add(new Live(arrow, body, collapsed));
        }
    }

    /**
     * The arrows in panels Bitwig still holds, so a change of the option reaches them: Bitwig keeps an Inspector panel
     * (the Track Inspector for the whole session), so waiting for a rebuild would leave its arrows. Weak references: a
     * panel Bitwig drops takes its entry with it.
     */
    private static final List<Live> LIVE = new ArrayList<>();

    private static final class Live {
        final WeakReference<dAd> arrow;
        final List<WeakReference<dve>> body = new ArrayList<>();
        final AtomicBoolean collapsed;

        Live(dAd arrow, List<dve> body, AtomicBoolean collapsed) {
            this.arrow = new WeakReference<>(arrow);
            this.collapsed = collapsed;
            for (dve widget : body) this.body.add(new WeakReference<>(widget));
        }

        /** Shows or hides the arrow, and the body to match. False once the arrow is gone, so the entry can be dropped. */
        boolean apply(boolean arrows) {
            dAd control = arrow.get();
            if (control == null) return false;
            try {
                control.t_(arrows);
                boolean shown = !(arrows && collapsed.get());
                for (WeakReference<dve> ref : body) {
                    dve widget = ref.get();
                    if (widget != null) widget.t_(shown);
                }
            } catch (Throwable t) {
                if (REPORTED.add("live")) Registry.LOG.log("minimise blocks: applying the option to a shown block failed", t);
            }
            return true;
        }
    }
}

package bml.panels;

import bitwig.obf.aYp; // the arranger's content widget
import bitwig.obf.bsO; // the coloured bar of a track header
import bitwig.obf.dWb; // a row or column of child widgets
import bitwig.obf.dnF; // padding around a widget: left, right, top, bottom
import bitwig.obf.dve; // a widget
import bitwig.obf.edr; // a text label: wIw() / Hnt(float) its horizontal alignment
import com.bitwig.base.geom.hgq; // a corner: cfM top left, MRY top right, Hnt bottom left, FzB bottom right
import com.bitwig.graphics.SYo; // a canvas

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;

/**
 * Two independent settings, with the headers on either side of the arranger. Track controls on the
 * Left reverses each header's content row, so the meter and buttons come first
 * ({@link TrackHeaders#controlsLeft()}). Track colour bar on the Right puts the colour bar after the
 * header, a group's nesting strip after its children, and the bar's automation notch on its left
 * edge, facing the content ({@link TrackHeaders#colourBarRight()}). The hooks are in SidesHooks.
 *
 * Bitwig lays a row's children out in list order, with no fixed positions, so reversing a freshly
 * built row mirrors it. A track's header is built as
 *
 *   row [colour bar] [header content and its lanes]
 *   content row: [2] [icon or fold button] [name] [controls over the volume] [6] [meter], padding 1 left, 3 right
 *
 * and a group's as [colour bar] [header], above [7-unit nesting strip] [children]. Each step here
 * runs once per build, on widgets not yet shown, and leaves Bitwig's order on any failure.
 */
final class MirroredHeaders {
    /** Whether the bar being painted has its automation notch mirrored, and the bar's width. Painting is on one thread. */
    private static boolean notchMirrored;
    private static double notchBarWidth;
    /** See nameLabel. */
    private static edr lastNameLabel;
    /** A label's horizontal alignment: each line against its right edge. */
    private static final float RIGHT_ALIGNED = 1f;

    private MirroredHeaders() {
    }

    // ---------- Build time ----------

    /** The header content row, reversed, with its padding swapped to match. */
    static dnF headerContent(dve content, int left, int right, int top, int bottom) {
        if (TrackHeaders.controlsLeft() && content instanceof dWb row && reverse(row)) {
            return dnF.cfM(row, right, left, top, bottom);
        }
        return dnF.cfM(content, left, right, top, bottom);
    }

    /** The name label being built: btF.cfM(WSA, Z) makes it before btF.vpw builds the name cell. Building is on one thread. */
    static edr nameLabel(edr label) {
        lastNameLabel = label;
        return label;
    }

    /**
     * The name cell, [name] [solo/mute indicators] in Bitwig's build: the name takes the header's spare
     * width and its label draws each line from its left edge. With the controls on the Left this is
     * mirrored: [indicators] [name], and the label right-aligns each line (ecn.Hnt(float), Bitwig's own
     * horizontal alignment: 0 left, 1 right), so the name packs against the icon. Wrapping, the number
     * of lines and the ellipsis are Bitwig's, as they don't depend on the alignment.
     */
    static dWb nameCell(int spacing, dve[] children) {
        edr label = lastNameLabel;
        lastNameLabel = null;
        if (!TrackHeaders.controlsLeft() || children.length != 2) return dWb.cfM(spacing, children);
        float bitwigAlignment = 0f;
        try {
            if (label != null) {
                bitwigAlignment = label.wIw();
                label.Hnt(RIGHT_ALIGNED);
            }
            return dWb.cfM(spacing, new dve[] {children[1], children[0]});
        } catch (Throwable failure) {
            ChoosePanelSides.MOD.log("Name left as Bitwig lays it out", failure);
            try {
                if (label != null) label.Hnt(bitwigAlignment);
            } catch (Throwable ignored) {
                // Bitwig's call below still builds the cell
            }
            return dWb.cfM(spacing, children);
        }
    }

    /** The header (with its lanes) goes first in a track's or group's row, so the colour bar comes last. */
    static void colourBarLast(dWb row, dve header) {
        if (TrackHeaders.colourBarRight()) {
            try {
                row.IwV(header, 0);
                return;
            } catch (Throwable failure) {
                ChoosePanelSides.MOD.log("Colour bar left first", failure);
                try {
                    if (row.jm_().contains(header)) row.MJ(header);
                } catch (Throwable ignored) {
                    // falls through to Bitwig's call
                }
            }
        }
        row.HL(header);
    }

    /** A group's nesting strip goes after its children, on the colour bars' side. */
    static dWb groupChildren(int spacing, dve[] children) {
        if (TrackHeaders.colourBarRight() && children.length == 2) {
            try {
                return dWb.cfM(spacing, new dve[] {children[1], children[0]});
            } catch (Throwable failure) {
                ChoosePanelSides.MOD.log("Group strip left first", failure);
            }
        }
        return dWb.cfM(spacing, children);
    }

    private static boolean reverse(dWb row) {
        List<dve> original = new ArrayList<>();
        try {
            for (Object child : row.jm_()) {
                if (!(child instanceof dve widget)) return false;
                original.add(widget);
            }
            if (original.size() < 2) return false;
            for (dve child : original) row.MJ(child);
            for (int i = original.size() - 1; i >= 0; i--) row.HL(original.get(i));
            return true;
        } catch (Throwable failure) {
            ChoosePanelSides.MOD.log("Header left as Bitwig builds it", failure);
            restore(row, original);
            return false;
        }
    }

    private static void restore(dWb row, List<dve> original) {
        try {
            for (Object child : new ArrayList<Object>(row.jm_())) {
                if (child instanceof dve widget) row.MJ(widget);
            }
            for (dve child : original) row.HL(child);
        } catch (Throwable failure) {
            ChoosePanelSides.MOD.log("Could not restore the header's order", failure);
        }
    }

    // ---------- Paint: the automation notch on the colour bar ----------

    /**
     * Bitwig paints a notch on the bar's inner edge while the track's automation is open. This is the
     * check just before it; the mixer's bars are bsO too, so only bars inside the arranger are mirrored.
     */
    static boolean notchState(bsO bar) {
        boolean open = bar.Cuu();
        notchMirrored = false;
        if (open && TrackHeaders.colourBarRight()) {
            try {
                if (bar.TMF(aYp.class) != null) {
                    notchBarWidth = bar.Sxo();
                    notchMirrored = true;
                }
            } catch (Throwable failure) {
                notchMirrored = false;
            }
        }
        return open;
    }

    /** The notch's fill and its outline: flipped across the bar, the rounded corner with it. */
    static void notch(SYo canvas, double x, double y, double width, double height, double radius, EnumSet corners) {
        if (notchMirrored) {
            canvas.cfM(notchBarWidth - x - width, y, width, height, radius, flipped(corners));
        } else {
            canvas.cfM(x, y, width, height, radius, corners);
        }
    }

    /** hgq is Bitwig's corner enum; its compiled form carries no generic signature, so the set is raw here. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static EnumSet flipped(EnumSet corners) {
        EnumSet result = corners.clone();
        result.clear();
        for (Object corner : corners) {
            if (corner == hgq.cfM) result.add(hgq.MRY);
            else if (corner == hgq.MRY) result.add(hgq.cfM);
            else if (corner == hgq.Hnt) result.add(hgq.FzB);
            else if (corner == hgq.FzB) result.add(hgq.Hnt);
            else result.add(corner);
        }
        return result;
    }
}

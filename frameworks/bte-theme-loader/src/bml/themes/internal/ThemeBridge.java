package bml.themes.internal;

import java.io.File;
import java.io.InputStream;

import bitwig.obf.YBi; // a virtual file (Bitwig's resources and the file system)
import bitwig.obf.QSF; // the project's own entry in the track list, as widgets see it
import bitwig.obf.SEJ; // the same entry in the project, with its colour
import bitwig.obf.bsO; // a track header's colour bar
import bitwig.obf.aAz; // a bypassed device's colour filter
import bitwig.obf.aBq; // a deactivated device's colour filter
import bitwig.obf.aSN; // a Dynamics display
import bitwig.obf.anM; // a Dynamics device's colours
import bitwig.obf.are; // the Sampler's keyboard
import bitwig.obf.bdO; // a clip launcher slot or scene widget
import bitwig.obf.atn; // a Dynamics display
import bitwig.obf.eff; // the palette of named colours
import bitwig.obf.fK1; // a scene
import bitwig.obf.buO; // a track's widget
import bitwig.obf.cNP; // a colour filter
import bitwig.obf.cNQ; // a colour filter made of others in turn
import bitwig.obf.dpK; // Bitwig's font face loader: one face per font file
import bitwig.obf.dqA; // a text drawn in a rectangle
import bitwig.obf.efs; // Bitwig's font families
import bitwig.obf.dve; // a widget
import com.bitwig.base.geom.DoubleRectangle; // a rectangle
import com.bitwig.flt.widget.core.timeline.CcL; // a timeline painter with grid lines
import com.bitwig.flt.widget.core.timeline.SUv; // the cue marker lane, with grid lines
import com.bitwig.flt.widget.core.timeline.ZAx; // a timeline painter with grid lines
import com.bitwig.flt.widget.core.timeline.sal; // the timeline ruler, with grid lines
import com.bitwig.flt.widget.core.timeline.uJ2; // the piano roll's keyboard
import com.bitwig.flt.widget.core.timeline.wUk; // a timeline lane, with grid lines
import com.bitwig.flt.widget.core.timeline.yrc; // the arranger timeline's background
import com.bitwig.flt.widget.theme.ztR; // the arranger timeline's colours
import com.bitwig.graphics.OLR; // a font family: its own face, then fallbacks
import com.bitwig.graphics.SYo; // a canvas
import com.bitwig.graphics.WzZ; // a canvas that draws through a colour filter
import com.bitwig.graphics.skia.SkslFileSystem; // serves Bitwig's shader sources (Bitwig 6.1 and later)
import bitwig.obf.aOV; // the EQ device's colours
import bitwig.obf.eeY; // a named colour
import bitwig.obf.efb; // a colour model object (a named colour or a copy of one)
import bitwig.obf.efd; // how a named colour relates to its base
import bitwig.obf.iok; // a colour value (packed ARGB, immutable, often shared)
import bml.api.Arg;
import bml.api.At;
import bml.api.ForVersions;
import bml.api.Hook;
import bml.api.Return;
import bml.api.This;
import com.bitwig.flt.app.TL; // the application: sets up the preview caches at start
import com.bitwig.flt.widget.core.device.L1F; // the Note FX chain's colours
import com.bitwig.flt.widget.core.device.UZ3; // the wavetable preview cache
import com.bitwig.flt.widget.core.device.aVp; // the Grid module preview cache
import com.bitwig.flt.widget.core.device.fNT; // a device panel's control that resolves colours against its background
import com.bitwig.flt.widget.core.device.fFJ; // the impulse preview cache
import com.bitwig.flt.widget.core.device.mKX; // the curve preview cache

/**
 * The mod's hooks. Each forwards to {@link ThemeRuntime} (named colours, gradients, overlays) or
 * {@link HardcodedColors} (colours Bitwig computes instead of naming). Bitwig's colour values are
 * never changed: a themed colour is the theme's own value, handed to Bitwig in their place.
 */
public final class ThemeBridge {
    /** The name of the colour being registered on this thread, between the two registration hooks. */
    private static final ThreadLocal<String> REGISTERING = new ThreadLocal<>();
    /** The EQ pitch noted at entry; NaN when none. One holder per thread, so nothing is allocated per call. */
    private static final ThreadLocal<double[]> EQ_PITCH = ThreadLocal.withInitial(() -> new double[] {Double.NaN});
    /** The Note FX chain position noted at entry; -1 when none. */
    private static final ThreadLocal<int[]> NOTE_FX_INDEX = ThreadLocal.withInitial(() -> new int[] {-1});

    private ThemeBridge() {
    }

    /** A named colour is being registered: note its name for the store below. */
    @Hook(target = eeY.class, method = "cfM(Ljava/lang/String;Lefd;Liok;FFF)V", at = At.ENTRY,
          id = "note-theme-color-name-at-registration")
    public static void onColorRegistering(@Arg(0) String name) {
        REGISTERING.set(name);
    }

    /**
     * The named colour stores its value: it is recorded with Bitwig's value (so a later theme change
     * can set it, or put Bitwig's back), and the theme's value for the name is stored instead.
     */
    @Hook(target = eeY.class, method = "cfM(Ljava/lang/String;Lefd;Liok;FFF)V", at = At.REPLACE_CALL,
          id = "apply-theme-colors-at-registration",
          callOwner = eeY.class, call = "cfM(Lefd;Liok;FFF)V", occurrence = 1)
    public static void storeColor(eeY named, efd style, iok color, float a, float b, float c) {
        String name = REGISTERING.get();
        REGISTERING.remove();
        named.cfM(style, ThemeRuntime.registered(named, name, color), a, b, c);
    }

    /** Bitwig copies a colour (its style sheet derives shades from copies): a copy of a recorded colour follows it. */
    @Hook(target = efb.class, method = "IwV()LeeY;", at = At.WRAP_RETURN, id = "follow-copies-of-theme-colors")
    public static eeY onColorCopied(@Return eeY copy, @This efb source) {
        ThemeRuntime.copied(source, copy);
        return copy;
    }

    /** A colour derived by adding to its hue, saturation and brightness. */
    @Hook(target = iok.class, method = "hUR(FFF)Liok;", at = At.WRAP_RETURN,
          id = "bypass-additive-color-derivation-when-gradients-disabled")
    public static iok onAdditiveDerivation(@Return iok derived, @This iok original) {
        return ThemeRuntime.onGradientResult(derived, original);
    }

    /** A colour derived by scaling its saturation. */
    @Hook(target = iok.class, method = "TMF(FFF)Liok;", at = At.WRAP_RETURN,
          id = "bypass-scaled-saturation-color-derivation-when-gradients-disabled")
    public static iok onScaledDerivation(@Return iok derived, @This iok original) {
        return ThemeRuntime.onGradientResult(derived, original);
    }

    /** A virtual file is opened for reading: an overlay with the same path replaces it. */
    @Hook(target = YBi.class, method = "cfM()Ljava/io/InputStream;", at = At.WRAP_RETURN,
          id = "overlay-theme-resource-streams")
    public static InputStream onResourceStream(@Return InputStream stream, @This YBi file) {
        return ThemeRuntime.onResourceStream(stream, file);
    }

    // ---- Area colours (AreaColours): each painter's fill colour, by Bitwig Theme Editor 2.4.0's and 2.5.0's keys ----

    /* The arranger timeline's colour slots: Bitwig 6 fills them all from Grey 2 (and the grid lines). */

    @Hook(target = ztR.class, method = "IwV(Lcom/bitwig/flt/widget/theme/Rzi;Ljava/lang/String;)V", at = At.REPLACE_CALL,
          id = "area-timeline-top-level", callOwner = eff.class, call = "cfM(Ljava/lang/String;)LeeY;", occurrence = 1)
    public static eeY timelineTopLevel(eff palette, String name) {
        return "Grey 2".equals(name) ? AreaColours.timelineSlot(palette, name, "Top Level Timeline Background") : palette.cfM(name);
    }

    @Hook(target = ztR.class, method = "IwV(Lcom/bitwig/flt/widget/theme/Rzi;Ljava/lang/String;)V", at = At.REPLACE_CALL,
          id = "area-timeline-dark", callOwner = eff.class, call = "cfM(Ljava/lang/String;)LeeY;", occurrence = 2)
    public static eeY timelineDark(eff palette, String name) {
        return "Grey 2".equals(name) ? AreaColours.timelineSlot(palette, name, "Dark Timeline Background") : palette.cfM(name);
    }

    @Hook(target = ztR.class, method = "IwV(Lcom/bitwig/flt/widget/theme/Rzi;Ljava/lang/String;)V", at = At.REPLACE_CALL,
          id = "area-timeline-light", callOwner = eff.class, call = "cfM(Ljava/lang/String;)LeeY;", occurrence = 3)
    public static eeY timelineLight(eff palette, String name) {
        return "Grey 2".equals(name) ? AreaColours.timelineSlot(palette, name, "Light Timeline Background") : palette.cfM(name);
    }

    @Hook(target = ztR.class, method = "IwV(Lcom/bitwig/flt/widget/theme/Rzi;Ljava/lang/String;)V", at = At.REPLACE_CALL,
          id = "area-timeline-irrelevant", callOwner = eff.class, call = "cfM(Ljava/lang/String;)LeeY;", occurrence = 4)
    public static eeY timelineIrrelevant(eff palette, String name) {
        return "Grey 2".equals(name) ? AreaColours.timelineSlot(palette, name, "Irrelevant Timeline Background") : palette.cfM(name);
    }

    @Hook(target = ztR.class, method = "IwV(Lcom/bitwig/flt/widget/theme/Rzi;Ljava/lang/String;)V", at = At.REPLACE_CALL,
          id = "area-timeline-pattern", callOwner = eff.class, call = "cfM(Ljava/lang/String;)LeeY;", occurrence = 6)
    public static eeY timelinePattern(eff palette, String name) {
        return "Grey 2".equals(name) ? AreaColours.timelineSlot(palette, name, "Timeline Background Pattern") : palette.cfM(name);
    }

    @Hook(target = ztR.class, method = "IwV(Lcom/bitwig/flt/widget/theme/Rzi;Ljava/lang/String;)V", at = At.REPLACE_CALL,
          id = "area-timeline-primary-grid", callOwner = eff.class, call = "cfM(Ljava/lang/String;)LeeY;", occurrence = 9)
    public static eeY timelinePrimaryGrid(eff palette, String name) {
        return "Grid Line (Primary)".equals(name) ? AreaColours.timelineSlot(palette, name, "Timeline Primary Grid") : palette.cfM(name);
    }

    @Hook(target = ztR.class, method = "IwV(Lcom/bitwig/flt/widget/theme/Rzi;Ljava/lang/String;)V", at = At.REPLACE_CALL,
          id = "area-timeline-secondary-grid", callOwner = eff.class, call = "cfM(Ljava/lang/String;)LeeY;", occurrence = 10)
    public static eeY timelineSecondaryGrid(eff palette, String name) {
        return "Grid Line (Secondary)".equals(name) ? AreaColours.timelineSlot(palette, name, "Timeline Secondary Grid") : palette.cfM(name);
    }

    /** The arranger timeline's background, as Bitwig blends it from Grey 2 to 4: the theme's Dark or Light key instead. */
    @Hook(target = yrc.class, method = "MRY(Ldve;)Liok;", at = At.WRAP_RETURN, id = "area-timeline-background")
    public static iok timelineBackground(@Return iok stock) {
        return AreaColours.or(AreaColours.timeline, stock);
    }

    /** A scene without a colour of its own (Bitwig's grey). */
    @Hook(target = fK1.class, method = "eej()V", at = At.REPLACE_CALL, id = "area-scene-without-colour",
          callOwner = iok.class, call = "cfM(I)Liok;", occurrence = 1)
    public static iok sceneWithoutColour(int grey) {
        return AreaColours.sceneWithoutColour(iok.cfM(grey));
    }

    /** A scene header's colour as it paints: an uncoloured scene follows the theme at once. */
    @Hook(target = bdO.class, method = "a_(Lcom/bitwig/graphics/SYo;)V", at = At.REPLACE_CALL, id = "area-scene-colour-at-paint",
          callOwner = bdO.class, call = "pYg()Liok;", occurrence = 1)
    public static iok sceneColourAtPaint(bdO widget) {
        return AreaColours.sceneAtPaint(widget.pYg());
    }

    /** The project's own colour, as a project works it out when it is opened. */
    @Hook(target = SEJ.class, method = "xYP()Liok;", at = At.WRAP_RETURN, id = "area-project-colour")
    public static iok projectColour(@Return iok stock) {
        return AreaColours.or(AreaColours.project, stock);
    }

    /**
     * The bar above the arranger's track headers: the project's colour, as it paints. The project keeps the colour it
     * worked out when it was opened, so this follows the theme chosen now, and is Bitwig's own again without one.
     */
    @Hook(target = bsO.class, method = "qFI()Liok;", at = At.WRAP_RETURN, id = "area-project-bar")
    public static iok projectBar(@Return iok stock, @This bsO bar) {
        return bar.ifN() instanceof QSF ? AreaColours.or(AreaColours.project, SEJ.MJ) : stock;
    }

    /** The Dynamics display's background, in both of its displays. */
    @Hook(target = atn.class, method = "cfM(Lcom/bitwig/graphics/SYo;)V", at = At.REPLACE_CALL, id = "area-dynamics-background",
          callOwner = anM.class, call = "iHb()Liok;", occurrence = 1)
    public static iok dynamicsBackground(anM device) {
        return AreaColours.or(AreaColours.dynamics, device.iHb());
    }

    @Hook(target = aSN.class, method = "cfM(Lcom/bitwig/graphics/SYo;)V", at = At.REPLACE_CALL, id = "area-dynamics-background-2",
          callOwner = anM.class, call = "iHb()Liok;", occurrence = 1)
    public static iok dynamicsBackground2(anM device) {
        return AreaColours.or(AreaColours.dynamics, device.iHb());
    }

    /* The Dynamics display's lines (Bitwig Theme Editor 2.5.0), in both displays: each is its own colour of the device's. */

    @Hook(target = atn.class, method = "cfM(Lcom/bitwig/graphics/SYo;)V", at = At.REPLACE_CALL, id = "area-dynamics-grid-line",
          callOwner = anM.class, call = "qoU()Liok;", occurrence = 1)
    public static iok dynamicsGrid(anM device) {
        return AreaColours.or(AreaColours.dynamicsGrid, device.qoU());
    }

    @Hook(target = aSN.class, method = "cfM(Lcom/bitwig/graphics/SYo;)V", at = At.REPLACE_CALL, id = "area-dynamics-grid-line-2",
          callOwner = anM.class, call = "qoU()Liok;", occurrence = 1)
    public static iok dynamicsGrid2(anM device) {
        return AreaColours.or(AreaColours.dynamicsGrid, device.qoU());
    }

    @Hook(target = atn.class, method = "cfM(Lcom/bitwig/graphics/SYo;)V", at = At.REPLACE_CALL, id = "area-dynamics-centre-line",
          callOwner = anM.class, call = "MIO()Liok;", occurrence = 1)
    public static iok dynamicsCentre(anM device) {
        return AreaColours.or(AreaColours.dynamicsCentre, device.MIO());
    }

    @Hook(target = aSN.class, method = "cfM(Lcom/bitwig/graphics/SYo;)V", at = At.REPLACE_CALL, id = "area-dynamics-centre-line-2",
          callOwner = anM.class, call = "MIO()Liok;", occurrence = 1)
    public static iok dynamicsCentre2(anM device) {
        return AreaColours.or(AreaColours.dynamicsCentre, device.MIO());
    }

    @Hook(target = atn.class, method = "cfM(Lcom/bitwig/graphics/SYo;)V", at = At.REPLACE_CALL, id = "area-dynamics-input-line",
          callOwner = anM.class, call = "TMF()Liok;", occurrence = 1)
    public static iok dynamicsInput(anM device) {
        return AreaColours.or(AreaColours.dynamicsInput, device.TMF());
    }

    @Hook(target = aSN.class, method = "cfM(Lcom/bitwig/graphics/SYo;)V", at = At.REPLACE_CALL, id = "area-dynamics-input-line-2",
          callOwner = anM.class, call = "TMF()Liok;", occurrence = 1)
    public static iok dynamicsInput2(anM device) {
        return AreaColours.or(AreaColours.dynamicsInput, device.TMF());
    }

    @Hook(target = atn.class, method = "cfM(Lcom/bitwig/graphics/SYo;)V", at = At.REPLACE_CALL, id = "area-dynamics-meter-line",
          callOwner = anM.class, call = "lYc()Liok;", occurrence = 1)
    public static iok dynamicsMeter(anM device) {
        return AreaColours.or(AreaColours.dynamicsMeter, device.lYc());
    }

    @Hook(target = aSN.class, method = "cfM(Lcom/bitwig/graphics/SYo;)V", at = At.REPLACE_CALL, id = "area-dynamics-meter-line-2",
          callOwner = anM.class, call = "lYc()Liok;", occurrence = 1)
    public static iok dynamicsMeter2(anM device) {
        return AreaColours.or(AreaColours.dynamicsMeter, device.lYc());
    }

    /*
     * The timelines' grid lines (Bitwig Theme Editor 2.5.0): each painter takes Bitwig's grid colour
     * (from the grid preferences) and gives it the line's strength; that last step is replaced.
     */

    @Hook(target = wUk.class, method = "cfM(F)Liok;", at = At.REPLACE_CALL, id = "area-timeline-grid-lines",
          callOwner = iok.class, call = "cfM(F)Liok;", occurrence = 1)
    public static iok gridLines(iok grid, float strength) {
        return AreaColours.gridLine(grid, strength);
    }

    @Hook(target = CcL.class, method = "cfM(F)Liok;", at = At.REPLACE_CALL, id = "area-timeline-grid-lines-2",
          callOwner = iok.class, call = "cfM(F)Liok;", occurrence = 1)
    public static iok gridLines2(iok grid, float strength) {
        return AreaColours.gridLine(grid, strength);
    }

    @Hook(target = ZAx.class, method = "cfM(F)Liok;", at = At.REPLACE_CALL, id = "area-timeline-grid-lines-3",
          callOwner = iok.class, call = "cfM(F)Liok;", occurrence = 1)
    public static iok gridLines3(iok grid, float strength) {
        return AreaColours.gridLine(grid, strength);
    }

    @Hook(target = sal.class, method = "cfM(F)Liok;", at = At.REPLACE_CALL, id = "area-timeline-ruler-grid-lines",
          callOwner = iok.class, call = "cfM(F)Liok;", occurrence = 1)
    public static iok rulerGridLines(iok grid, float strength) {
        return AreaColours.gridLine(grid, strength);
    }

    @Hook(target = SUv.class, method = "cfM(F)Liok;", at = At.REPLACE_CALL, id = "area-timeline-cue-grid-lines",
          callOwner = iok.class, call = "cfM(F)Liok;", occurrence = 1)
    public static iok cueGridLines(iok grid, float strength) {
        return AreaColours.gridLine(grid, strength);
    }

    /** The piano roll keyboard's white keys. */
    @Hook(target = uJ2.class, method = "hUR(Lcom/bitwig/graphics/SYo;)V", at = At.REPLACE_CALL,
          id = "area-piano-roll-white-keys", callOwner = SYo.class, call = "Hnt(Liok;)V", occurrence = 2)
    public static void pianoWhite(SYo canvas, iok stock) {
        canvas.Hnt(AreaColours.or(AreaColours.pianoWhite, stock));
    }

    /** The lines between its white keys, in the black keys' colour, as Bitwig draws them. */
    @Hook(target = uJ2.class, method = "hUR(Lcom/bitwig/graphics/SYo;)V", at = At.REPLACE_CALL,
          id = "area-piano-roll-key-lines", callOwner = SYo.class, call = "Hnt(Liok;)V", occurrence = 3)
    public static void pianoLines(SYo canvas, iok stock) {
        canvas.Hnt(AreaColours.or(AreaColours.pianoBlack, stock));
    }

    /** Its black keys. */
    @Hook(target = uJ2.class, method = "hUR(Lcom/bitwig/graphics/SYo;)V", at = At.REPLACE_CALL,
          id = "area-piano-roll-black-keys", callOwner = SYo.class, call = "Hnt(Liok;)V", occurrence = 4)
    public static void pianoBlack(SYo canvas, iok stock) {
        canvas.Hnt(AreaColours.or(AreaColours.pianoBlack, stock));
    }

    /* The Sampler keyboard's seven key fills: each is told by Bitwig's own colour for it. */

    @Hook(target = are.class, method = "cfM(Lcom/bitwig/graphics/SYo;DIDI)V", at = At.REPLACE_CALL,
          id = "area-sampler-key-1", callOwner = SYo.class, call = "Hnt(Liok;)V", occurrence = 1)
    public static void samplerKey1(SYo canvas, iok stock) {
        canvas.Hnt(AreaColours.sampler(stock));
    }

    @Hook(target = are.class, method = "cfM(Lcom/bitwig/graphics/SYo;DIDI)V", at = At.REPLACE_CALL,
          id = "area-sampler-key-2", callOwner = SYo.class, call = "Hnt(Liok;)V", occurrence = 2)
    public static void samplerKey2(SYo canvas, iok stock) {
        canvas.Hnt(AreaColours.sampler(stock));
    }

    @Hook(target = are.class, method = "cfM(Lcom/bitwig/graphics/SYo;DIDI)V", at = At.REPLACE_CALL,
          id = "area-sampler-key-3", callOwner = SYo.class, call = "Hnt(Liok;)V", occurrence = 3)
    public static void samplerKey3(SYo canvas, iok stock) {
        canvas.Hnt(AreaColours.sampler(stock));
    }

    @Hook(target = are.class, method = "cfM(Lcom/bitwig/graphics/SYo;DIDI)V", at = At.REPLACE_CALL,
          id = "area-sampler-key-4", callOwner = SYo.class, call = "Hnt(Liok;)V", occurrence = 4)
    public static void samplerKey4(SYo canvas, iok stock) {
        canvas.Hnt(AreaColours.sampler(stock));
    }

    @Hook(target = are.class, method = "cfM(Lcom/bitwig/graphics/SYo;DIDI)V", at = At.REPLACE_CALL,
          id = "area-sampler-key-5", callOwner = SYo.class, call = "Hnt(Liok;)V", occurrence = 5)
    public static void samplerKey5(SYo canvas, iok stock) {
        canvas.Hnt(AreaColours.sampler(stock));
    }

    @Hook(target = are.class, method = "cfM(Lcom/bitwig/graphics/SYo;DIDI)V", at = At.REPLACE_CALL,
          id = "area-sampler-key-6", callOwner = SYo.class, call = "Hnt(Liok;)V", occurrence = 6)
    public static void samplerKey6(SYo canvas, iok stock) {
        canvas.Hnt(AreaColours.sampler(stock));
    }

    @Hook(target = are.class, method = "cfM(Lcom/bitwig/graphics/SYo;DIDI)V", at = At.REPLACE_CALL,
          id = "area-sampler-key-7", callOwner = SYo.class, call = "Hnt(Liok;)V", occurrence = 7)
    public static void samplerKey7(SYo canvas, iok stock) {
        canvas.Hnt(AreaColours.sampler(stock));
    }

    /** The Sampler keyboard's octave labels. */
    @Hook(target = are.class, method = "cfM(Lcom/bitwig/graphics/SYo;DIDII)V", at = At.REPLACE_CALL,
          id = "area-sampler-octave-text", callOwner = dqA.class,
          call = "cfM(Lcom/bitwig/graphics/SYo;Lcom/bitwig/base/geom/DoubleRectangle;Ljava/lang/String;Liok;)V", occurrence = 1)
    public static void samplerOctave(SYo canvas, DoubleRectangle where, String text, iok stock) {
        dqA.cfM(canvas, where, text, AreaColours.or(AreaColours.samplerOctave, stock));
    }

    /**
     * The Tuner's colours (Bitwig Theme Editor 2.5.0's Tuner keys). The Tuner exists from Bitwig 6.1,
     * and so does the class serving its shaders, so this hook is left out on 6.0, where the rest of
     * the framework loads as before. It runs when Bitwig compiles a shader, never per paint.
     */
    @ForVersions(from = "6.1")
    @Hook(target = SkslFileSystem.class, method = "getShaderSource", at = At.WRAP_RETURN, id = "tuner-shader-colours")
    public static String tunerShader(@Return String source, @Arg(0) String name) {
        return AreaColours.tunerShader(name, source);
    }

    /**
     * A disabled widget paints itself through a colour filter Bitwig makes for the paint. For a
     * track's header, with the theme's Deactivated Overlay, it paints through the theme's filter
     * instead (its tint and strength), on the canvas Bitwig's filter wraps. Other disabled widgets
     * (buttons and the like) keep Bitwig's, as in Bitwig Theme Editor.
     */
    @Hook(target = dve.class, method = "c_(Lcom/bitwig/graphics/SYo;)V", at = At.REPLACE_CALL,
          id = "area-deactivated-track-header", callOwner = dve.class, call = "Hnt(Lcom/bitwig/graphics/SYo;)V", occurrence = 1)
    public static void deactivatedHeader(dve widget, SYo filtered) {
        cNP themed = AreaColours.headerFilter;
        if (themed != null && widget instanceof buO && filtered instanceof WzZ bitwigs) {
            widget.Hnt(new WzZ(bitwigs.TMF(), themed));
        } else {
            widget.Hnt(filtered);
        }
    }

    /** A deactivated device's colour filter: its input, noted when the theme sets the tint. */
    @Hook(target = aBq.class, method = "transform(DDDD)[D", at = At.ENTRY, id = "area-deactivated-device-entry")
    public static void deactivatedDeviceInput(@Arg(0) double r, @Arg(1) double g, @Arg(2) double b) {
        AreaColours.deviceInput(r, g, b);
    }

    /** A deactivated device's colour filter: its output, with the theme's tint. */
    @Hook(target = aBq.class, method = "transform(DDDD)[D", at = At.WRAP_RETURN, id = "area-deactivated-device")
    public static double[] deactivatedDevice(@Return double[] out) {
        return AreaColours.device(out);
    }

    /** A bypassed device's colour filter: its input, noted when the theme sets the tint. */
    @Hook(target = aAz.class, method = "transform(DDDD)[D", at = At.ENTRY, id = "area-bypassed-device-entry")
    public static void bypassedDeviceInput(@Arg(0) double r, @Arg(1) double g, @Arg(2) double b) {
        AreaColours.deviceInput(r, g, b);
    }

    /** A bypassed device's colour filter: its output, with the theme's tint (one key for both, as Bitwig Theme Editor). */
    @Hook(target = aAz.class, method = "transform(DDDD)[D", at = At.WRAP_RETURN, id = "area-bypassed-device")
    public static double[] bypassedDevice(@Return double[] out) {
        return AreaColours.device(out);
    }

    /** A colour filter made of others: its input, noted when it is the one for deactivated tracks' clips and the theme sets the tint. */
    @Hook(target = cNQ.class, method = "transform(DDDD)[D", at = At.ENTRY, id = "area-deactivated-clips-entry")
    public static void deactivatedClipsInput(@This cNQ filter, @Arg(0) double r, @Arg(1) double g, @Arg(2) double b) {
        AreaColours.clipInput(filter, r, g, b);
    }

    /** The same filter's output: for deactivated tracks' clips, with the theme's tint. */
    @Hook(target = cNQ.class, method = "transform(DDDD)[D", at = At.WRAP_RETURN, allReturns = true,
          id = "area-deactivated-clips")
    public static double[] deactivatedClips(@Return double[] out, @This cNQ filter) {
        return AreaColours.clip(filter, out);
    }

    /** The EQ's colour for a pitch: noted here, used when the colour is returned. */
    @Hook(target = aOV.class, method = "cfM(DZ)Liok;", at = At.ENTRY, id = "theme-eq-procedural-pitch-entry")
    public static void captureEqPitch(@Arg(0) double pitch) {
        if (HardcodedColors.EQ) EQ_PITCH.get()[0] = pitch;
    }

    @Hook(target = aOV.class, method = "cfM(DZ)Liok;", at = At.WRAP_RETURN, id = "theme-eq-procedural-color-return")
    public static iok onEqColor(@Return iok color) {
        if (!HardcodedColors.EQ) return color;
        double[] noted = EQ_PITCH.get();
        double pitch = noted[0];
        noted[0] = Double.NaN;
        return Double.isNaN(pitch) ? color : HardcodedColors.eqColor(color, pitch);
    }

    /** The Note FX chain's colour for a position: noted here, used when the colour is returned. */
    @Hook(target = L1F.class, method = "cfM(I)Liok;", at = At.ENTRY, id = "theme-note-fx-index-entry")
    public static void captureNoteFxIndex(@Arg(0) int index) {
        if (HardcodedColors.NOTE_FX) NOTE_FX_INDEX.get()[0] = index;
    }

    @Hook(target = L1F.class, method = "cfM(I)Liok;", at = At.WRAP_RETURN, id = "theme-note-fx-procedural-color-return")
    public static iok onNoteFxColor(@Return iok color) {
        if (!HardcodedColors.NOTE_FX) return color;
        int[] noted = NOTE_FX_INDEX.get();
        int index = noted[0];
        noted[0] = -1;
        return index < 0 ? color : HardcodedColors.noteFxColor(color, index);
    }

    /*
     * Bitwig renders previews of Grid modules, wavetables, impulses and curves once, in theme
     * colours, and keeps them as PNGs in cache/previews/<kind>/, named by a hash of the item's
     * URI. Its four preview caches are given their folders at start; while a theme is on, each
     * gets a folder of the theme's own instead (see ThemeRuntime.previewCacheFolder), so themed
     * previews never land in, or are read from, Bitwig's own. The stock folders are kept so a
     * theme chosen later re-points the caches.
     */

    @Hook(target = TL.class, method = "wGc()V", at = At.REPLACE_CALL, id = "theme-module-preview-cache-folder",
          callOwner = aVp.class, call = "cfM(Ljava/io/File;)V", occurrence = 1)
    public static void setModulePreviewFolder(File folder) {
        ThemeRuntime.stockPreviewFolder(0, folder);
        aVp.cfM(ThemeRuntime.previewCacheFolder(folder));
    }

    @Hook(target = TL.class, method = "wGc()V", at = At.REPLACE_CALL, id = "theme-wavetable-preview-cache-folder",
          callOwner = UZ3.class, call = "cfM(Ljava/io/File;)V", occurrence = 1)
    public static void setWavetablePreviewFolder(File folder) {
        ThemeRuntime.stockPreviewFolder(1, folder);
        UZ3.cfM(ThemeRuntime.previewCacheFolder(folder));
    }

    @Hook(target = TL.class, method = "wGc()V", at = At.REPLACE_CALL, id = "theme-impulse-preview-cache-folder",
          callOwner = fFJ.class, call = "cfM(Ljava/io/File;)V", occurrence = 1)
    public static void setImpulsePreviewFolder(File folder) {
        ThemeRuntime.stockPreviewFolder(2, folder);
        fFJ.cfM(ThemeRuntime.previewCacheFolder(folder));
    }

    @Hook(target = TL.class, method = "wGc()V", at = At.REPLACE_CALL, id = "theme-curve-preview-cache-folder",
          callOwner = mKX.class, call = "cfM(Ljava/io/File;)V", occurrence = 1)
    public static void setCurvePreviewFolder(File folder) {
        ThemeRuntime.stockPreviewFolder(3, folder);
        mKX.cfM(ThemeRuntime.previewCacheFolder(folder));
    }

    /**
     * Bitwig adds a face to one of its font families (its own face, then the fallbacks for symbols
     * and other scripts): for a family the theme's fonts name, the theme's face goes first with the
     * characters its file has, and Bitwig's own face follows it for every character the theme's lacks.
     * Both take the theme's size factor. Once per face, when Bitwig builds its fonts.
     */
    @Hook(target = efs.class, method = "cfM(Lcom/bitwig/graphics/OLR;Ljava/lang/String;D)V", at = At.REPLACE_CALL,
          id = "font-family-face", callOwner = OLR.class, call = "cfM(Ljava/lang/String;Ljava/util/function/IntPredicate;D)V",
          occurrence = 1)
    public static void fontFamilyFace(OLR family, String file, java.util.function.IntPredicate covers, double factor) {
        ThemeFonts.addFace(family, file, covers, factor);
    }

    /**
     * Bitwig finds the file of a font face by its name: for the name {@link #fontFamilyFace} gave a
     * theme's face, the theme's file. Bitwig's own names keep Bitwig's files. Once per face.
     */
    @Hook(target = dpK.class, method = "Hnt(LIdX;)Lcom/bitwig/graphics/sQv;", at = At.REPLACE_CALL,
          id = "font-face-file", callOwner = YBi.class, call = "vpw()Ljava/io/File;", occurrence = 1)
    public static File fontFaceFile(YBi source) {
        File theme = null;
        try {
            theme = ThemeFonts.themeFile(String.valueOf(source.hUR()));
        } catch (Throwable t) {
            ThemeRuntime.MOD.log("A theme font couldn't be found", t);
        }
        return theme != null ? theme : source.vpw();
    }

    /**
     * A named colour resolved for a relative style ({@code dve}): the theme's value for the colour's
     * name, and the theme's {@code Knob Body} for "Same as background". Every return, since "Same as
     * background" returns early, with the widget's background.
     */
    @Hook(target = eeY.class, method = "cfM(Ldve;)Liok;", at = At.WRAP_RETURN, allReturns = true,
          id = "theme-relative-style-color-return")
    public static iok onRelativeStyle(@Return iok color, @This eeY named) {
        return HardcodedColors.relativeStyle(color, named);
    }

    /** A device panel control's colour for a value's type, resolved against its background. */
    @Hook(target = fNT.class, method = "cfM(Lcom/bitwig/graphics/SYo;LRlL;IIIILiok;)V", at = At.REPLACE_CALL,
          id = "panel-type-colour", callOwner = eeY.class, call = "cfM(Liok;)Liok;", occurrence = 1)
    public static iok panelTypeColour(eeY named, iok background) {
        return HardcodedColors.againstBackground(named, background);
    }

    /** The same control's Display Background. */
    @Hook(target = fNT.class, method = "cfM(Lcom/bitwig/graphics/SYo;LRlL;IIIILiok;)V", at = At.REPLACE_CALL,
          id = "panel-display-background", callOwner = eeY.class, call = "cfM(Liok;)Liok;", occurrence = 2)
    public static iok panelDisplayBackground(eeY named, iok background) {
        return HardcodedColors.againstBackground(named, background);
    }

    /** The same control's Knob Value Background. */
    @Hook(target = fNT.class, method = "cfM(Lcom/bitwig/graphics/SYo;IIIILRMV;Liok;)V", at = At.REPLACE_CALL,
          id = "panel-knob-value-background", callOwner = eeY.class, call = "cfM(Liok;)Liok;", occurrence = 1)
    public static iok panelKnobValueBackground(eeY named, iok background) {
        return HardcodedColors.againstBackground(named, background);
    }

    /** The same control's Button background. */
    @Hook(target = fNT.class, method = "cfM(Liok;)Liok;", at = At.REPLACE_CALL,
          id = "panel-button-background", callOwner = eeY.class, call = "cfM(Liok;)Liok;", occurrence = 1)
    public static iok panelButtonBackground(eeY named, iok background) {
        return HardcodedColors.againstBackground(named, background);
    }

    /** A named colour resolved against a background colour: the theme's {@code Knob Body} for the knob body. */
    @Hook(target = eeY.class, method = "cfM(Liok;)Liok;", at = At.WRAP_RETURN, allReturns = true,
          id = "theme-knob-body-against-background")
    public static iok onAgainstBackground(@Return iok color, @This eeY named) {
        return HardcodedColors.knobBodyAgainstBackground(color, named);
    }
}

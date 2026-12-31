package bml.nitro;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import bml.nitro.internal.LiveRefresh;
import bml.nitro.internal.NitroRegistration;

/**
 * Framework: Nitro Devices, for other mods. A mod that writes a {@code .bwdevice},
 * {@code .bwmodulator} or {@code .bwmodule} file into one of the folders listed in Device Folders
 * calls {@link #refresh()} to have it in Bitwig without a restart. {@link #files(String)} lists the
 * files the framework registered.
 */
public final class NitroDevices {
    private NitroDevices() {
    }

    /**
     * Checks the listed folders again and applies what is new while Bitwig runs: new files are
     * registered and load unlocked, a folder that gains its first file of a kind becomes a library,
     * and the libraries that gained, changed or lost files are reindexed, so the browser shows them.
     * A changed file's loaded copy is dropped, so the next insert reads the new file.
     *
     * <p>Callable from any thread; it returns at once. Refreshes run one at a time. Called before
     * Bitwig's libraries have started, it waits for them. The future always completes normally.
     *
     * <p>Removing a folder, and renaming a file whose UUID is already registered, still need a
     * restart: {@link Result#restartNeeded()} says so.
     */
    public static CompletableFuture<Result> refresh() {
        return LiveRefresh.refresh().thenApply(o -> new Result(o.added(), o.rescanned(), o.problems(), o.restartNeeded(),
            o.devices(), o.modulators(), o.modules()));
    }

    /**
     * The folder where files of one kind that mods generate are saved (a device builder's devices, a merger's Grid
     * modules), created if needed: the folder the user chose for that kind in Patchbay's Device Folders, or with none
     * the framework's own {@code generated/devices}, {@code generated/modules} or {@code generated/modulators}, always
     * scanned. The same for every mod. Ask again for each save: the user can change it. Use {@link #outputFile} to
     * name a file in it.
     *
     * @param kind {@code "device"}, {@code "modulator"} or {@code "module"} (any case)
     * @throws IllegalArgumentException for any other kind
     */
    public static Path outputFolder(String kind) throws java.io.IOException {
        return bml.nitro.internal.OutputFolders.folder(kind);
    }

    /**
     * Where mod {@code modId} may save {@code fileName} (with the kind's extension: {@code .bwdevice}, {@code .bwmodule},
     * {@code .bwmodulator}) in {@link #outputFolder}. Refused with {@link java.nio.file.FileAlreadyExistsException} when
     * a file of that name is there that this mod didn't save, or that changed since it did: another mod's, the user's.
     * After writing it, call {@link #outputWritten}, then {@link #refresh()}.
     */
    public static Path outputFile(String modId, String kind, String fileName) throws java.io.IOException {
        return bml.nitro.internal.OutputFolders.claim(modId, kind, fileName);
    }

    /** Records that {@code modId} saved {@code file}, as it is now (its SHA-256), so it can be replaced or removed later. */
    public static void outputWritten(String modId, Path file) throws java.io.IOException {
        bml.nitro.internal.OutputFolders.written(modId, file);
    }

    /** The files {@code modId} saved ({@link #outputWritten}) that are still there, in any folder, in the order saved. */
    public static List<Path> outputFiles(String modId) {
        return bml.nitro.internal.OutputFolders.writtenBy(modId);
    }

    /**
     * Deletes {@code file} if {@code modId} saved it and it is unchanged since (an older copy left in a folder chosen
     * before); else leaves it. Returns whether it went.
     */
    public static boolean removeOutput(String modId, Path file) throws java.io.IOException {
        return bml.nitro.internal.OutputFolders.removeIfUnchanged(modId, file);
    }

    /**
     * The files the framework has registered with Bitwig, of one kind, by UUID: the file Bitwig loads
     * for that UUID now, from the user's Device Folders or a mod's folders. In registration order.
     * The map is an unmodifiable snapshot; a later {@link #refresh()} may change what the next call
     * returns. Empty before the framework's first scan (early in Bitwig's start). A UUID Bitwig already
     * had, a refused file and a duplicate are not registered, so they are not listed.
     *
     * @param kind {@code "device"}, {@code "modulator"} or {@code "module"} (any case)
     * @throws IllegalArgumentException for any other kind
     */
    public static Map<UUID, Path> files(String kind) {
        String key = kind == null ? "" : kind.trim().toUpperCase(Locale.ROOT);
        if (!key.equals("DEVICE") && !key.equals("MODULATOR") && !key.equals("MODULE"))
            throw new IllegalArgumentException("kind must be device, modulator or module: " + kind);
        return NitroRegistration.registeredFiles(key);
    }

    /**
     * A module view: a panel item kind a mod offers as a view of a Grid module type, declared in the mod's panel items
     * descriptor under {@code "module_views"}. A tool that places a module's views (Grid Device Builder) lists it next to
     * the module's own displays and shows it with {@link #item}.
     *
     * @param kind   the panel item kind that draws it
     * @param label  what tools call it
     * @param mod    the mod that offers it
     * @param w      its own width, in grid cells
     * @param h      its own height, in grid cells
     * @param growsW whether it stretches in width
     * @param growsH whether it stretches in height
     */
    public record ModuleView(String kind, String label, String mod, int w, int h, boolean growsW, boolean growsH) {
    }

    /**
     * The views the enabled mods offer for a Grid module type (its UUID), in Patchbay's order. Only kinds in use count:
     * a view whose kind is refused, or that names another mod's kind, is left out. Empty when there are none. Since 1.8.0.
     */
    public static List<ModuleView> moduleViews(UUID moduleType) {
        List<ModuleView> out = new java.util.ArrayList<>();
        if (moduleType == null) return out;
        for (var v : bml.nitro.internal.items.PanelItems.moduleViews(moduleType))
            out.add(new ModuleView(v.kind(), v.label(), v.modId(), v.w(), v.h(), v.growsW(), v.growsH()));
        return out;
    }

    /**
     * The panel item kinds in use (those a {@code nitro.item:<kind>} marker draws), each with the ID of the mod that registers
     * it. For tools that let the user place an item, such as an editor of module panels. Since 1.9.0.
     */
    public static Map<String, String> itemKinds() {
        return new java.util.TreeMap<>(bml.nitro.internal.items.PanelItems.mods());
    }

    /**
     * Builds the widget of a panel item kind for a module's panel ({@code panel}: Bitwig's panel being built, whose owner
     * is the module's contents), as for a {@code nitro.item:} marker there with these settings: the same factory, owner
     * and lookups. For tools that show a module view in place of the module's own display. Call on Bitwig's UI thread.
     * Returns Bitwig's widget, or null when the kind isn't in use or can't be built (logged). Since 1.8.0.
     */
    public static Object item(String kind, Map<String, String> settings, Object panel) {
        return bml.nitro.internal.items.PanelItems.item(kind, settings, panel);
    }

    /**
     * Paints a panel item kind's widget once, outside Bitwig's panels, for tools that show what a widget looks like (Grid
     * Device Builder's editor draws a module view this way): the kind's {@link bml.nitro.widget.CustomWidget}, made by
     * its factory with {@code settings} as the marker's, given an offline context ({@link bml.nitro.widget.ModuleContext#offline}:
     * {@code values} answers its reads; no live data, modulation or gestures) and painted on {@code surface} at
     * {@code width} x {@code height} pixels, {@code unit} pixels a panel cell. Only kinds whose factory is a
     * {@link bml.nitro.widget.WidgetItem} can be painted. Any thread; the widget's own code runs here, so a failure is
     * caught. Returns null when painted, else why not (in words, for a log). Since 1.9.0.
     */
    public static String preview(String kind, Map<String, String> settings, bml.nitro.widget.ModuleContext.Offline values,
                                 bml.nitro.widget.Canvas.Surface surface, double width, double height, double unit) {
        return bml.nitro.widget.WidgetPreview.paint(bml.nitro.internal.items.PanelItems.factory(kind), kind,
                settings == null ? Map.of() : settings, values, surface, width, height, unit);
    }

    /**
     * A custom view: a panel item kind a mod offers to any host that supplies its data (Plug-in Panels' Custom view),
     * declared in the mod's panel items descriptor under {@code "custom_views"}. Since 1.9.0.
     *
     * @param kind   the panel item kind that draws it
     * @param label  what tools call it
     * @param mod    the mod that offers it
     * @param width  its own width, in layout units
     * @param height its own height, in layout units
     * @param levels the audio levels it reads: "input", "output"
     * @param roles  its parameter roles, in order: {name, hint, unit, min, max, scale} (hint: continuous, stepped, toggle or "";
     *               the real units as declared, each "" when the role declares none; min and max as numbers)
     */
    public record CustomView(String kind, String label, String mod, int width, int height, List<String> levels, List<String[]> roles) {
    }

    /** The custom views the enabled mods offer, in Patchbay's order: kinds in use only. Empty when there are none. Since 1.9.0. */
    public static List<CustomView> customViews() {
        List<CustomView> out = new java.util.ArrayList<>();
        for (var v : bml.nitro.internal.items.PanelItems.customViews()) {
            List<String[]> roles = new java.util.ArrayList<>();
            for (var r : v.roles()) {
                var u = r.units();
                roles.add(u == null ? new String[]{ r.name(), r.hint(), "", "", "", "" }
                                    : new String[]{ r.name(), r.hint(), u.unit(), Double.toString(u.min()), Double.toString(u.max()), u.scale() });
            }
            out.add(new CustomView(v.kind(), v.label(), v.modId(), v.width(), v.height(), v.levels(), List.copyOf(roles)));
        }
        return out;
    }

    /**
     * Builds a custom view for a host other than a Grid module: the kind's widget, reading its roles and levels from
     * {@code source} ({@link bml.nitro.widget.ViewSource}), sized by {@code settings} "w" and "h" (layout units).
     * {@code owner} is what the view belongs to (the plug-in's contents), for the factory; it may be null. Call on
     * Bitwig's UI thread. Returns Bitwig's widget, or null when the view isn't offered or can't be built (logged).
     * A paint failure afterwards drops the view: it draws nothing. Since 1.9.0.
     */
    public static Object view(String kind, Map<String, String> settings, bml.nitro.widget.ViewSource source, Object owner) {
        return bml.nitro.internal.items.PanelItems.view(kind, settings, source, owner);
    }

    /**
     * This new Grid module or modulator doesn't get the modulations its file names ({@link OwnModulation}): the mod that puts
     * it in makes its own. Call it before that, on the object made from the file; any other object is left as it is.
     * Since 1.9.0-dev.35.
     */
    public static void withoutFileModulations(Object item) {
        bml.nitro.internal.OwnModulations.loaded(item);
    }

    /**
     * What a refresh did.
     *
     * @param added         files registered by this refresh, all kinds together
     * @param rescanned     libraries added or reindexed
     * @param problems      what couldn't be done, in words for the user; empty if nothing
     * @param restartNeeded whether something found needs a restart of Bitwig to take effect
     * @param devices       of {@code added}: {@code .bwdevice} files
     * @param modulators    of {@code added}: {@code .bwmodulator} files
     * @param modules       of {@code added}: {@code .bwmodule} files (Grid modules)
     */
    public record Result(int added, int rescanned, List<String> problems, boolean restartNeeded,
                         int devices, int modulators, int modules) {
    }
}

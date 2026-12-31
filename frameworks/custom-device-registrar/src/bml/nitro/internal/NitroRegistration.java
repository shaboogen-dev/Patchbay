package bml.nitro.internal;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

import bitwig.obf.I1J; // an item's saved record (any)
import bitwig.obf.Iu; // an item's saved record
import bitwig.obf.AU; // the native device library (.bwdevice files)
import bitwig.obf.Bb; // the native modulator library (.bwmodulator files)
import bitwig.obf.Bh; // the native module library (.bwmodule files)
import bitwig.obf.Cal; // a text Bitwig shows
import bitwig.obf.iG; // the device descriptions
import bitwig.obf.iJ; // the modulator descriptions
import bitwig.obf.iK; // the module descriptions
import bitwig.obf.EE; // the native libraries' owner: creates and binds them
import bitwig.obf.EX; // a native library (base of the three)
import bitwig.obf.GRZ; // a controller script's insertion point (InsertionPoint)
import bitwig.obf.MY; // the native device kind of an index segment
import bitwig.obf.Oo; // native device search
import bitwig.obf.PRZ; // a library folder's file access
import bitwig.obf.Xa; // the application context
import bitwig.obf.Wix; // an index scope: the index segments a browser query reads
import bitwig.obf.YBi; // a virtual file
import bitwig.obf.hLr; // an entitlement row for one UUID
import bitwig.obf.iJW; // the application context facade used by the device document cache
import bitwig.obf.pYi; // the entitlement state
import bitwig.obf.RlL; // a panel item
import bitwig.obf.aQA; // Bitwig's panel widget factory
import bitwig.obf.aQC; // the panel being built
import bitwig.obf.aQr; // Bitwig's builder of one kind of panel item
import bitwig.obf.aRf; // Bitwig's wavetable panel item
import bitwig.obf.dve; // a widget
import bitwig.obf.qnQ; // a panel item's data model
import bitwig.obf.AlY;
import bitwig.obf.Dh2; // expand a modulator (action)
import bitwig.obf.Fot; // a parameter
import bitwig.obf.HFS; // a Grid module's contents, as the Inspector reads them
import bitwig.obf.K2G; // a document object
import bitwig.obf.LJt; // an object's name, observable
import bitwig.obf.Qvs; // a Grid module, as its panel reads it
import bitwig.obf.R1Z; // a device's contents, as its panel reads them
import bitwig.obf.W2w; // a Nitro atom at work
import bitwig.obf.aKh; // the Inspector's page of Grid modules
import bitwig.obf.bna; // a device tile on a controller's display
import bitwig.obf.bns; // a device tile on a controller's display (the list)
import bitwig.obf.dfh; // a panel's data
import bitwig.obf.dut; // a text label widget
import bitwig.obf.g1C; // a modulator, as the Inspector reads it
import bitwig.obf.gvB; // a modulator, as its slot reads it
import bitwig.obf.jsd; // a device, as a controller's display reads it
import bml.api.Arg;
import bml.api.At;
import bml.api.ForVersions;
import bml.api.Hook;
import bml.api.Return;
import bml.api.This;
import com.bitwig.base.serial.file.CuM; // a document reader: every read of a file goes through cfM(YBi, Map), which opens its stream
import com.bitwig.flt.app.CHR; // the application
import com.bitwig.flt.device.Jkg; // a module type reference
import com.bitwig.flt.device.oRV; // a modulator type reference
import com.bitwig.flt.device.MVg; // a device or module type
import com.bitwig.flt.document.core.master.Kiy; // a project's licence check of its devices, modulators and modules
import com.bitwig.flt.document.core.master.device.AxS; // a device in a project
import com.bitwig.flt.document.core.master.device.IcG; // a Grid patch
import com.bitwig.flt.document.core.master.device.tad; // a modulator in a project
import com.bitwig.flt.document.core.master.device.nZA; // a device's modulators
import com.bitwig.flt.document.core.master.device.rSf; // a module in a Grid patch
import com.bitwig.flt.document.core.master.device.uDU; // the Grid a device keeps its modules in (fixed_module_grid)
import com.bitwig.flt.document.core.master.FB1; // the list of items a licence is missing for
import com.bitwig.flt.document.core.master.device.BVs; // an item's contents
import com.bitwig.flt.document.core.master.device.CcL; // a modulator's contents
import com.bitwig.flt.document.core.master.device.Mwz; // the contents of a device that can hold modulators
import com.bitwig.flt.document.core.master.device.RYd; // an item's contents (base)
import com.bitwig.flt.document.core.master.device.SaG; // a native device's contents
import com.bitwig.flt.document.core.master.device.hpW; // a Grid module's contents
import com.bitwig.flt.document.core.master.device.tay; // connecting Grid modules
import com.bitwig.flt.document.core.master.device.xlG; // a device (base)
import com.bitwig.flt.widget.core.device.DyG; // a Grid module's panel
import com.bitwig.flt.widget.core.device.THR; // a native device's panel
import com.bitwig.flt.widget.core.device.nDD; // a modulator's slot
import com.bitwig.flt.widget.core.device.wQh; // a modulator's panel in the Inspector
import com.bitwig.flt.packaging.core.Wkj; // the native device registry
import com.bitwig.flt.packaging.core.WzZ; // a native package kind: DEVICE, MODULATOR, MODULE
import bml.nitro.internal.items.PanelItems;
import bml.nitro.internal.items.WavetableDisplays;

/**
 * Registers the Nitro devices, modulators and modules found through the mod's config with Bitwig:
 * adds them to the native device registry, grants their entitlements, supplies their search
 * keywords, and adds their folders as extra native library roots. A UUID Bitwig already has stays
 * Bitwig's: a copy of one of its own devices changes nothing. {@link LiveRefresh} adds what is new
 * while Bitwig runs, through the same state.
 */
public final class NitroRegistration {
    /** The extra roots by {@link #rootKey}, kept reachable for the session. */
    static final Map<String, EX> ROOTS = new ConcurrentHashMap<>();
    /** Bitwig's own library folder per kind, which is never added again. */
    static final Map<String, File> STOCK_ROOTS = new ConcurrentHashMap<>();
    /** The libraries' owner, noted when Bitwig creates its libraries. */
    static volatile EE owner;
    /** The entries the registry took: set while the registry is set up, added to by a refresh. */
    static volatile List<RegistrarConfig.Entry> registered = List.of();
    /** The file each registered UUID was found in. */
    static volatile Map<UUID, File> scannedFiles = Map.of();
    /** Each registered file's size and time when it was last seen, to tell when it changed. */
    static volatile Map<UUID, String> stamps = Map.of();
    /** Every file found by the last scan, registered or not, by path, with its size and time. */
    static volatile Map<String, String> folderFiles = Map.of();

    private NitroRegistration() {
    }

    /** The registry is set up: register each entry like Bitwig's own, unless Bitwig already has its UUID. */
    @Hook(target = Wkj.class, method = "<clinit>", at = At.BEFORE_RETURN, id = "orng-install-native-entries")
    public static void install() {
        List<RegistrarConfig.Entry> taken = new ArrayList<>();
        Map<UUID, File> files = new HashMap<>();
        Map<UUID, String> seen = new HashMap<>();
        HotReload.update();
        try {
            folderFiles = snapshot(RegistrarConfig.get().files());
            List<RegistrarConfig.Entry> entries = RegistrarConfig.get().entries();
            if (entries.isEmpty()) {
                RegistrarConfig.MOD.log("no configured registrations");
                return;
            }
            for (RegistrarConfig.Entry entry : entries) {
                if (Wkj.cfM(entry.uuid())) {
                    RegistrarConfig.MOD.log("skipping " + entry.name() + ", Bitwig already has uuid=" + entry.uuid());
                    continue;
                }
                CodeCheck.Refusal refused = entry.file() == null ? null : CodeCheck.refusal(entry.file().toFile());
                if (refused != null) {
                    RegistrarConfig.MOD.log("not registering " + entry.file() + ": " + refused.message());
                    continue;
                }
                register(entry);
                taken.add(entry);
                if (entry.file() != null) {
                    files.put(entry.uuid(), entry.file().toFile());
                    seen.put(entry.uuid(), stamp(entry.file().toFile()));
                }
            }
            RegistrarConfig.MOD.log("registry complete: " + taken.size() + " " + (taken.size() == 1 ? "entry" : "entries"));
        } catch (Throwable t) {
            RegistrarConfig.report("install", t);
        } finally {
            registered = List.copyOf(taken);
            scannedFiles = Map.copyOf(files);
            stamps = Map.copyOf(seen);
            try {
                Descriptions.update(registered, scannedFiles, RegistrarConfig.get());
            } catch (Throwable t) {
                RegistrarConfig.report("descriptions", t);
            }
        }
    }

    /**
     * The files registered of a kind (DEVICE, MODULATOR or MODULE), by UUID, in registration order: the
     * file Bitwig loads for each UUID now. An unmodifiable snapshot.
     */
    public static Map<UUID, java.nio.file.Path> registeredFiles(String kind) {
        Map<UUID, File> files = scannedFiles;
        Map<UUID, java.nio.file.Path> out = new java.util.LinkedHashMap<>();
        for (RegistrarConfig.Entry entry : registered) {
            if (!entry.kind().equals(kind)) continue;
            File file = files.get(entry.uuid());
            if (file != null) out.put(entry.uuid(), file.getAbsoluteFile().toPath().normalize());
        }
        return java.util.Collections.unmodifiableMap(out);
    }

    /** Adds one entry to Bitwig's native registry. */
    static void register(RegistrarConfig.Entry entry) {
        String path = registryPath(entry.kind(), entry.name());
        Wkj.cfM(entry.uuid(), entry.name(), WzZ.valueOf(entry.kind()), path, false); // register a native package
        RegistrarConfig.MOD.log("registered " + entry.kind() + " " + entry.name() + " uuid=" + entry.uuid()
            + " registryPath=" + path + (entry.file() == null ? "" : " source=" + entry.file()));
    }

    /** Project recall looks up a package by UUID before opening its document. */
    @Hook(target = iJW.class, method = "cfM(Ljava/util/UUID;)Ljava/io/File;", at = At.REPLACE_CALL,
          id = "resolve-scanned-native-package-file", callOwner = Xa.class,
          call = "MRY(Ljava/util/UUID;)Ljava/io/File;", occurrence = 1)
    public static File packageFile(Xa context, UUID uuid) {
        File scanned = scannedFiles.get(uuid);
        return scanned != null ? scanned : context.MRY(uuid);
    }

    /**
     * A controller script inserts a device by UUID ({@code InsertionPoint.insertBitwigDevice}): a registered file is
     * inserted from where the scan found it, not from Bitwig's own library, where it isn't.
     */
    @Hook(target = GRZ.class, method = "insertBitwigDevice(Ljava/util/UUID;)V", at = At.REPLACE_CALL,
          id = "resolve-scanned-file-for-controller-insert", callOwner = CHR.class,
          call = "cfM(Ljava/util/UUID;)Ljava/io/File;", occurrence = 1)
    public static File controllerInsertFile(CHR application, UUID uuid) {
        File scanned = scannedFiles.get(uuid);
        return scanned != null ? scanned : application.cfM(uuid);
    }

    /** A new entitlement state: add a row for every registered UUID to each of its three UUID catalogues. */
    @Hook(target = pYi.class, method = "<init>()V", at = At.BEFORE_RETURN, id = "orng-grant-native-entitlements")
    public static void grant(@This pYi state) {
        addRows(state);
    }

    /**
     * A copy of an entitlement state, which Bitwig publishes when it changes one flag, and which a
     * refresh publishes to hand the new rows to every open project. The copy has the original's
     * rows already; this adds those registered since.
     */
    @Hook(target = pYi.class, method = "<init>(LpYi;)V", at = At.BEFORE_RETURN, id = "grant-native-entitlements-on-copy")
    public static void grantCopy(@This pYi state) {
        addRows(state);
    }

    @SuppressWarnings("unchecked")
    private static void addRows(pYi state) {
        try {
            if (RegistrarConfig.get().entries().isEmpty() && registered.isEmpty()) return;
            Wkj.cfM(new UUID(0, 0)); // sets the registry up if it isn't yet, so what it took is known
            List<RegistrarConfig.Entry> entries = registered;
            List<HashMap<UUID, Object>> catalogues = List.of(state.Z1C(), state.dnz(), state.OzW());
            int inserts = 0;
            for (RegistrarConfig.Entry entry : entries) {
                for (HashMap<UUID, Object> catalogue : catalogues) {
                    if (!catalogue.containsKey(entry.uuid())) {
                        catalogue.put(entry.uuid(), new hLr(entry.uuid()));
                        inserts++;
                    }
                }
            }
            RegistrarConfig.MOD.log("entitlements complete: entries=" + entries.size() + " map inserts=" + inserts);
        } catch (Throwable t) {
            RegistrarConfig.report("grant", t);
        }
    }

    /*
     * A file whose Nitro programs Bitwig can't decode (made for another Bitwig version) makes the
     * audio engine stop when it is inserted. The scan doesn't register it, but the browser lists
     * every file in a listed folder, and early in Bitwig's start the check can't run yet. So every
     * load of a file in a listed folder is checked too: a refused file fails to load as a file
     * Bitwig can't read does, with the reason, and nothing reaches the audio engine.
     */

    /**
     * Bitwig's document reader opens a file's stream: every read of a file goes through here, whatever asked for it (the
     * document caches that inserts, project recall, pastes and presets load a device, modulator or module from, the
     * browser's previews, a hot reload). For a refused file in a listed folder (a program that doesn't decode, a data
     * array too large for the audio engine) the reader gets a stream that fails with the refusal's reason, so Bitwig's
     * own read fails as it does for a file it can't read, and nothing of the file reaches a document or the engine.
     *
     * <p>The refusal can't be thrown from a hook: Patchbay keeps a hook's exceptions out of Bitwig, so a throwing hook
     * blocks nothing. The exception has to come from Bitwig's own code, here from its read of the stream. A file that
     * can't be opened fails the same way, at its first read. The check's own read gets the file's stream (CodeCheck
     * answers null while it reads).
     */
    @Hook(target = CuM.class, method = "cfM(LYBi;Ljava/util/Map;)Ljava/lang/Object;", at = At.REPLACE_CALL,
          id = "refuse-file-on-read", callOwner = YBi.class, call = "cfM()Ljava/io/InputStream;", occurrence = 1)
    public static InputStream documentStream(YBi source) {
        try {
            File file = source.vpw(); // vpw(): the file, or null for other sources
            if (file != null && DeviceScan.kindOf(file.getName()) != null && inListedFolder(file)) {
                CodeCheck.Refusal refused = CodeCheck.refusal(file);
                if (refused != null) return new RefusedStream(new IOException(refused.message()));
            }
        } catch (Throwable t) {
            RegistrarConfig.report("read check", t);
        }
        try {
            return source.cfM(); // cfM(): the file's stream
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) { // Bitwig's names carry no throws clause: an IOException when the file can't be opened
            return new RefusedStream(e instanceof IOException io ? io : new IOException(e));
        }
    }

    /** A stream whose every read fails with one exception. */
    static final class RefusedStream extends InputStream {
        private final IOException why;

        RefusedStream(IOException why) { this.why = why; }

        private IOException failure() { return new IOException(why.getMessage(), why); }

        @Override public int read() throws IOException { throw failure(); }
        @Override public int read(byte[] b, int off, int len) throws IOException { throw failure(); }
        @Override public long skip(long n) throws IOException { throw failure(); }
        @Override public int available() throws IOException { throw failure(); }
    }

    /** Whether a file is in one of the configured folders (or a subfolder). */
    static boolean inListedFolder(File file) {
        java.nio.file.Path path = file.getAbsoluteFile().toPath().normalize();
        for (String kind : List.of("DEVICE", "MODULATOR", "MODULE"))
            for (String directory : RegistrarConfig.get().directories(kind))
                if (path.startsWith(new File(directory).getAbsoluteFile().toPath().normalize())) return true;
        return false;
    }

    /** Bitwig looks up a module's description by its name: a registered file's own when Bitwig has none ({@link Descriptions}). */
    @Hook(target = iK.class, method = "cfM(Ljava/lang/String;)LCal;", at = At.WRAP_RETURN, allReturns = true,
          id = "module-description-from-file")
    public static Cal moduleDescription(@Return Cal text, @Arg(0) String name) {
        return Descriptions.module(text, name);
    }

    /** Bitwig looks up a device's description by its name: a registered file's own when Bitwig has none. */
    @Hook(target = iG.class, method = "cfM(Ljava/lang/String;)LCal;", at = At.WRAP_RETURN, allReturns = true,
          id = "device-description-from-file")
    public static Cal deviceDescription(@Return Cal text, @Arg(0) String name) {
        return Descriptions.device(text, name);
    }

    /** Bitwig looks up a modulator's description by its name: a registered file's own when Bitwig has none. */
    @Hook(target = iJ.class, method = "cfM(Ljava/lang/String;)LCal;", at = At.WRAP_RETURN, allReturns = true,
          id = "modulator-description-from-file")
    public static Cal modulatorDescription(@Return Cal text, @Arg(0) String name) {
        return Descriptions.modulator(text, name);
    }

    /**
     * The native devices' index, which the browser's Device filter lists and the Bitwig node and device search query:
     * Bitwig's gives only its own library's devices, so each device folder's library adds its devices to it. The
     * arrow button of a device from these folders then selects it in the Device column, where it can be cleared. Each
     * call builds a new index, so a folder added while Bitwig runs counts from the browser's next query.
     */
    @Hook(target = EE.class, method = "MJ()LWix;", at = At.WRAP_RETURN, id = "device-filter-lists-nitro-devices")
    public static Wix deviceIndex(@Return Wix index) {
        try {
            for (Map.Entry<String, EX> e : ROOTS.entrySet())
                if (e.getKey().startsWith("DEVICE|")) e.getValue().cfM(index, MY.nVd()); // add its native-device segments
        } catch (Throwable t) {
            RegistrarConfig.report("device filter", t);
        }
        return index;
    }

    /** Native search asks for a package's keywords: when Bitwig has none for a configured entry, use the configured ones. */
    @Hook(target = Oo.class, method = "cfM(Ljava/lang/String;Lcom/bitwig/flt/packaging/core/WzZ;Ljava/util/function/Function;)Ljava/util/Set;",
          at = At.REPLACE_CALL, id = "orng-runtime-description-keywords",
          callOwner = Function.class, call = "apply", occurrence = 1)
    public static Object keywords(Function<Object, Object> stockKeywords, Object name) {
        return RegistrarConfig.keywords(stockKeywords, name);
    }

    /** Bitwig creates its device library: create it, then add the configured device folders. */
    @Hook(target = EE.class, method = "MIO", at = At.REPLACE_CALL, id = "add-and-bind-native-device-root",
          callOwner = AU.class, call = "cfM(Ljava/io/File;LPRZ;LEE;)LAU;", occurrence = 1)
    public static AU deviceLibrary(File stockRoot, PRZ files, EE owner) {
        AU root = AU.cfM(stockRoot, files, owner);
        addRoots("DEVICE", stockRoot, owner);
        return root;
    }

    /** Bitwig creates its modulator library: create it, then add the configured modulator folders. */
    @Hook(target = EE.class, method = "ODA", at = At.REPLACE_CALL, id = "add-and-bind-native-modulator-root",
          callOwner = Bb.class, call = "cfM(Ljava/io/File;LPRZ;LEE;)LBb;", occurrence = 1)
    public static Bb modulatorLibrary(File stockRoot, PRZ files, EE owner) {
        Bb root = Bb.cfM(stockRoot, files, owner);
        addRoots("MODULATOR", stockRoot, owner);
        return root;
    }

    /** Bitwig creates its module library: create it, then add the configured module folders. */
    @Hook(target = EE.class, method = "vpw", at = At.REPLACE_CALL, id = "add-and-bind-native-module-root",
          callOwner = Bh.class, call = "cfM(Ljava/io/File;LPRZ;LEE;)LBh;", occurrence = 1)
    public static Bh moduleLibrary(File stockRoot, PRZ files, EE owner) {
        Bh root = Bh.cfM(stockRoot, files, owner);
        addRoots("MODULE", stockRoot, owner);
        return root;
    }

    /** Creates a library of the kind for each configured folder and binds it to the owner, as Bitwig binds its own. */
    private static void addRoots(String kind, File stockRoot, EE libraries) {
        owner = libraries;
        STOCK_ROOTS.put(kind, stockRoot.getAbsoluteFile());
        for (String directory : RegistrarConfig.get().directories(kind)) bindRoot(kind, directory, libraries);
    }

    /**
     * Creates and binds a library of the kind for a folder, unless it has one. Once Bitwig's libraries
     * have started, binding starts the new library, which indexes the folder; that needs Bitwig's UI
     * thread. Returns whether a library was added.
     */
    static boolean bindRoot(String kind, String directory, EE libraries) {
        File folder = new File(directory).getAbsoluteFile();
        try {
            String key = rootKey(kind, folder);
            if (ROOTS.containsKey(key)) return false;
            File stockRoot = STOCK_ROOTS.get(kind);
            if (stockRoot != null && folder.toPath().normalize().equals(stockRoot.toPath().normalize())) {
                RegistrarConfig.MOD.log(kind + ": skipping " + folder + ", it is Bitwig's own library folder");
                return false;
            }
            if (!folder.isDirectory()) {
                RegistrarConfig.MOD.log(kind + ": skipping " + folder + ", not a folder");
                return false;
            }
            PRZ files = YBi.MRY(folder).Ucl(); // the folder's file access
            EX root = create(kind, folder, files, libraries);
            if (root == null) {
                RegistrarConfig.MOD.log(kind + ": Bitwig created no library for " + folder);
                return false;
            }
            root.cfM(libraries.fFs().iHb(), libraries); // bind to the owner's lifecycle
            ROOTS.put(key, root);
            RegistrarConfig.MOD.log(kind + ": added library folder " + folder);
            return true;
        } catch (Throwable t) {
            RegistrarConfig.report(kind + " folder " + folder, t);
            return false;
        }
    }

    /** A library of the kind for a folder, as Bitwig creates its own. */
    private static EX create(String kind, File folder, PRZ files, EE libraries) {
        return switch (kind) {
            case "DEVICE" -> AU.cfM(folder, files, libraries);
            case "MODULATOR" -> Bb.cfM(folder, files, libraries);
            case "MODULE" -> Bh.cfM(folder, files, libraries);
            default -> null;
        };
    }

    /** The key of a kind's library for a folder. */
    static String rootKey(String kind, File folder) {
        return kind + "|" + folder.getAbsoluteFile().toPath().normalize();
    }

    /** Each file by its normalized path, with its size and time. */
    static Map<String, String> snapshot(List<File> files) {
        Map<String, String> out = new HashMap<>();
        for (File file : files) out.put(file.getAbsoluteFile().toPath().normalize().toString(), stamp(file));
        return Map.copyOf(out);
    }

    /** A file's size and modification time, or "" if it can't be read. */
    static String stamp(File file) {
        return file.isFile() ? file.length() + ":" + file.lastModified() : "";
    }

    /** The registry's package-relative path, as Bitwig's own entries have: DEVICE + "Foo" → devices/Foo.bwdevice. */
    private static String registryPath(String kind, String name) {
        String lower = kind.toLowerCase(Locale.ROOT);
        return lower + "s/" + name + ".bw" + lower;
    }

    /**
     * Bitwig's panel factory, building one panel item: the framework's panel item for a marker, Bitwig's for the rest
     * ({@link PanelItems}). Never throws: an item Bitwig's own builder can't build is skipped ({@link PanelGuard}), since
     * the loader's fallback, Bitwig's original call again, would throw the same way and close Bitwig.
     */
    @Hook(id = "panel-item", target = aQA.class, method = "cfM(LRlL;LaQC;)Ldve;",
          at = At.REPLACE_CALL, callOwner = aQr.class, call = "cfM(LRlL;LaQC;)Ldve;", occurrence = 1)
    public static dve panelItem(final aQr builder, final RlL item, final aQC host) {
        ModuleReload.panelBuilt(item); // always: turning hot reload on later finds the Grids on screen
        try {
            return PanelItems.build(builder, item, host);
        } catch (Throwable t) {
            return PanelGuard.skipped(item, t);
        }
    }

    /**
     * Bitwig's wavetable panel item, binding its data_model and building its display: a module's observer handed to an
     * item that has none first ({@link WavetableDisplays}), then Bitwig's own call.
     */
    @Hook(id = "wavetable-display-observer", target = aRf.class, method = "MRY(LDsG;LaQC;)V",
          at = At.REPLACE_CALL, callOwner = aRf.class, call = "Hnt(LqnQ;)V", occurrence = 1)
    public static void wavetableModel(final aRf item, final qnQ model) {
        WavetableDisplays.beforeBind(item, model);
        item.Hnt(model); // Hnt(qnQ): bind the data_model and build the display
    }

    // Hot reload (ModuleReload): only does something while hot reload is on and a reload runs.

    /** A hot reload's replace of a module: the old module's values go into the new one first. */
    @Hook(target = IcG.class, method = "cfM(Lcom/bitwig/flt/document/core/master/device/rSf;Lcom/bitwig/flt/document/core/master/device/rSf;ZLcom/bitwig/base/async/oRV;)V",
          at = At.ENTRY, id = "hot-reload-keep-values") // IcG.cfM(old, new, flag, callback): replace a module
    public static void moduleReplacing(@Arg(0) rSf from, @Arg(1) rSf to) {
        ModuleReload.replacing(from, to);
        OwnModulations.replacing(from, to);
    }

    /** After any replace: a module replaced by a new one of its own type gets the modulations its file names. */
    @Hook(target = IcG.class, method = "cfM(Lcom/bitwig/flt/document/core/master/device/rSf;Lcom/bitwig/flt/document/core/master/device/rSf;ZLcom/bitwig/base/async/oRV;)V",
          at = At.BEFORE_RETURN, allReturns = true, id = "own-modulations-module-replaced")
    public static void moduleReplaced(@Arg(0) rSf from) {
        OwnModulations.replaced(from);
    }

    /** During a hot reload, a replacement of the same type is a real replacement, not a preset load. */
    @Hook(target = IcG.class, method = "cfM(Lcom/bitwig/flt/document/core/master/device/rSf;Lcom/bitwig/flt/document/core/master/device/rSf;ZLcom/bitwig/base/async/oRV;)V",
          at = At.REPLACE_CALL, callOwner = Jkg.class, call = "cfM(Lcom/bitwig/flt/device/MVg;)Z", occurrence = 1,
          id = "hot-reload-replace") // Jkg.cfM(MVg): the same type
    public static boolean sameModuleType(Jkg a, MVg b) {
        return ModuleReload.sameType(a, b);
    }

    // Missing Nitro content (MissingItems): Bitwig's licence check reads each item's type, which for an item whose file
    // nothing registered is null inside Bitwig's getter. Read it here instead; on that failure the item is locked. These
    // never throw: the loader's answer to a hook that throws is Bitwig's own call again, which would close Bitwig.

    /** The licence check of a device: its type's UUID, or one with no row when the device's file is missing. */
    @ForVersions(from = "6.1")
    @Hook(target = Kiy.class, method = "cfM(Lcom/bitwig/flt/document/core/master/device/AxS;)Z", at = At.REPLACE_CALL,
          callOwner = AxS.class, call = "cfM()Ljava/util/UUID;", occurrence = 1, id = "lock-missing-nitro-device")
    public static UUID checkedDevice(AxS device) {
        try {
            return device.cfM(); // cfM(): the device type's UUID
        } catch (RuntimeException e) { // NullPointerException: no contents and no reference
            return MissingItems.locked("device", device, e);
        }
    }

    /**
     * Before 6.1 the licence check reads a device's type inline, with no call of its own to hook, so the device's type
     * getter answers instead: its reference, or one with no row when the device's file is missing. Unlike the check's
     * hooks, this one answers every reader of a missing device's type, which would otherwise fail the same way.
     */
    @ForVersions(before = "6.1")
    @Hook(target = AxS.class, method = "cfM()Ljava/util/UUID;", at = At.REPLACE_CALL, callOwner = AxS.class,
          call = "AVR()Lcom/bitwig/flt/device/Wkj;", occurrence = 1, id = "lock-missing-nitro-device-before-6-1")
    public static com.bitwig.flt.device.Wkj deviceType(AxS device) {
        try {
            return device.AVR(); // AVR(): the device's type reference
        } catch (RuntimeException e) { // NullPointerException: no contents and no reference
            return new com.bitwig.flt.device.Wkj(MissingItems.locked("device", device, e), 0);
        }
    }

    /** The licence check of a modulator: its type, or one with no row when the modulator's file is missing. */
    @Hook(target = Kiy.class, method = "cfM(Lcom/bitwig/flt/document/core/master/device/tad;)V", at = At.REPLACE_CALL,
          callOwner = tad.class, call = "iW2()Lcom/bitwig/flt/device/oRV;", occurrence = 1, id = "lock-missing-nitro-modulator")
    public static oRV checkedModulator(tad modulator) {
        try {
            return modulator.iW2(); // iW2(): the modulator's type
        } catch (RuntimeException e) { // NullPointerException: no contents and no reference
            return new oRV(MissingItems.locked("modulator", modulator, e), 0);
        }
    }

    /** The licence check of a Grid module: its type, or one with no row when the module's file is missing. */
    @Hook(target = Kiy.class, method = "cfM(Lcom/bitwig/flt/document/core/master/device/rSf;)V", at = At.REPLACE_CALL,
          callOwner = rSf.class, call = "Pgx()Lcom/bitwig/flt/device/Jkg;", occurrence = 1, id = "lock-missing-nitro-module")
    public static Jkg checkedModule(rSf module) {
        try {
            return module.Pgx(); // Pgx(): the module's type
        } catch (RuntimeException e) { // NullPointerException: no contents and no reference
            return new Jkg(MissingItems.locked("Grid module", module, e), 0);
        }
    }

    // A project opens: Bitwig reads a saved device's values into the Grid that holds its modules (class 3892,
    // fixed_module_grid), then makes two corrections meant for its own Polymer, by module number and without looking at how
    // many there are. A device of the user's with fewer modules made it throw, and Bitwig closed: the project could not be
    // opened any more. One with more lost the fourth module's setting. Devices this framework registered skip both.

    /** The fourth module's AFFECT_VOICE_LIFETIME, switched off. */
    @Hook(target = uDU.class, method = "MRY(LXk3;LpZk;)V", at = At.REPLACE_CALL, callOwner = uDU.class, call = "SI()V",
          occurrence = 1, id = "keep-registered-device-module-4") // MRY(Xk3, pZk): reads the saved values into the Grid
    public static void correctModule4(uDU grid) {
        if (corrects(grid, 4)) grid.SI();
    }

    /** A cable between the modules 11 and 15 of a device named Polymer. */
    @Hook(target = uDU.class, method = "MRY(LXk3;LpZk;)V", at = At.REPLACE_CALL, callOwner = uDU.class, call = "abo()V",
          occurrence = 1, id = "keep-registered-device-polymer")
    public static void correctPolymer(uDU grid) {
        if (corrects(grid, 15)) grid.abo();
    }

    /** Whether Bitwig may correct this Grid: not a registered device's, nor one without that many modules. Never throws. */
    private static boolean corrects(uDU grid, int modules) {
        try {
            if (grid.lYc() < modules) return false; // lYc(): how many modules it has
            return !(grid.GIX() instanceof AxS device && scannedFiles.containsKey(device.cfM())); // GIX(): its device; cfM(): the type's UUID
        } catch (Throwable t) {
            RegistrarConfig.report("open a device's Grid", t);
            return true;
        }
    }

    // What a user can do with an item whose Nitro file is missing (delete, cut, select, deactivate, replace, and so on).
    //
    // Such an item has no contents, only the record the project saved. Bitwig allows for that nearly everywhere: it
    // saves, copies and pastes the record as it is, and asks for the contents before it uses them. In the places below it
    // doesn't ask, and Bitwig closes. Each hook stands at one such use: with contents it makes Bitwig's own call, without
    // them it answers "nothing there".
    //
    // The item never gets stand-in contents: Bitwig writes the saved record back only while an item has no contents, so
    // with a stand-in the next save would replace what the user saved, and putting the file back wouldn't bring it back.

    private static final String MISSING = "Missing"; // Bitwig's own word for an item without contents

    // A missing device keeps its record too.

    /**
     * A project opens: Bitwig loads a device from its record in two steps, and after the second it lets go of the record,
     * also when the first found no file. The device then had neither contents nor record: Bitwig closed while opening the
     * project, and a save would have lost what the device held. A device without contents keeps its record, as Bitwig
     * lets a modulator and a Grid module do.
     */
    @Hook(target = xlG.class, method = "AeR()V", at = At.REPLACE_CALL, callOwner = xlG.class, call = "cfM(LI1J;)V",
          occurrence = 1, id = "keep-record-of-missing-device") // AeR(): the second step; cfM(I1J): sets the record
    public static void letGoOfRecord(xlG device, I1J record) {
        if (record == null && device instanceof AxS && MissingItems.isMissing(device)) return;
        device.cfM((Iu) record);
    }

    // Delete, cut, and delete all: a modulator or Grid module of a Nitro device.

    /** The atoms of an item being removed, which the device lets go of. Before 6.0.11 Bitwig doesn't do this. */
    @ForVersions(from = "6.0.11")
    @Hook(target = xlG.class, method = "cfM(Lcom/bitwig/flt/document/core/master/device/JXO;)V", at = At.REPLACE_CALL,
          callOwner = RYd.class, call = "SQN()Ljava/util/List;", occurrence = 1, id = "delete-missing-item")
    public static List removedAtoms(RYd contents) {
        return contents == null ? List.of() : contents.SQN();
    }

    // Select a Grid module: the Inspector counts the module's inputs and outputs.

    @Hook(target = aKh.class, method = "cfM(LHFS;)I", at = At.REPLACE_CALL, callOwner = HFS.class,
          call = "SQN()Ljava/util/List;", occurrence = 1, id = "select-missing-module-1")
    public static List inspectedAtoms(HFS contents) {
        return contents == null ? List.of() : contents.SQN();
    }

    @Hook(target = aKh.class, method = "MRY(LHFS;)I", at = At.REPLACE_CALL, callOwner = HFS.class,
          call = "SQN()Ljava/util/List;", occurrence = 1, id = "select-missing-module-2")
    public static List inspectedAtoms2(HFS contents) {
        return contents == null ? List.of() : contents.SQN();
    }

    // Deactivate a Grid module.

    @Hook(target = rSf.class, method = "MRY(Z)V", at = At.REPLACE_CALL, callOwner = hpW.class, call = "BBT()V",
          occurrence = 1, id = "deactivate-missing-module")
    public static void deactivated(hpW contents) {
        if (contents != null) contents.BBT();
    }

    // Replace a Grid module or modulator, and drop a module on another's port.

    /** The values taken over from the replaced item. */
    @Hook(target = com.bitwig.flt.document.core.master.device.conversion.hgq.class, method = "E3()V",
          at = At.REPLACE_CALL, callOwner = BVs.class, call = "SQN()Ljava/util/List;", occurrence = 1,
          id = "replace-missing-item")
    public static List replacedAtoms(BVs contents) {
        return contents == null ? List.of() : contents.SQN();
    }

    @Hook(target = com.bitwig.flt.document.core.master.device.conversion.pCj.class, method = "cfM(LMyV;)V",
          at = At.REPLACE_CALL, callOwner = hpW.class, call = "qoU()LAlY;", occurrence = 1, id = "replace-missing-module-state")
    public static AlY replacedState(hpW contents) {
        return contents == null ? null : contents.qoU();
    }

    /** The state read above, given to the new module: left as it is when the old one had none. */
    @Hook(target = com.bitwig.flt.document.core.master.device.conversion.pCj.class, method = "cfM(LMyV;)V",
          at = At.REPLACE_CALL, callOwner = hpW.class, call = "cfM(LAlY;)V", occurrence = 1, id = "replace-missing-module-new-state")
    public static void newState(hpW contents, AlY state) {
        if (state != null) contents.cfM(state);
    }

    /** The type of the module dropped on a port. */
    @Hook(target = tay.class, method = "cfM(Lcom/bitwig/flt/document/core/master/device/rSf;Lcom/bitwig/flt/document/core/master/device/rSf;Ljava/lang/String;Lcom/bitwig/flt/document/core/master/device/TRr;)V",
          at = At.REPLACE_CALL, callOwner = hpW.class, call = "luv()Lcom/bitwig/flt/device/Jkg;", occurrence = 1,
          id = "connect-missing-module")
    public static Jkg connectedType(hpW contents) {
        return contents == null ? new Jkg(MissingItems.NO_ROW, 0) : contents.luv();
    }

    // Menus, labels and the list of missing licences.

    /** The right-click menu of a device: its panel, which may add entries of its own. */
    @Hook(target = THR.class, method = "cfM(LdKW;DDLeoV;)V", at = At.REPLACE_CALL, callOwner = R1Z.class,
          call = "RDJ()Ldfh;", occurrence = 1, id = "menu-of-missing-device")
    public static dfh menuPanel(R1Z contents) {
        return contents == null ? null : contents.RDJ();
    }

    /** The device's own name, for its description. */
    @Hook(target = AxS.class, method = "ar_()LCal;", at = At.REPLACE_CALL, callOwner = SaG.class,
          call = "hUR()Ljava/lang/String;", occurrence = 1, id = "label-of-missing-device")
    public static String deviceName(SaG contents) {
        return contents == null ? MISSING : contents.hUR();
    }

    /** Saving a preset or inserting an item with no licence lists it by name. */
    @Hook(target = FB1.class, method = "cfM(Lcom/bitwig/flt/document/core/master/device/hgq;)V", at = At.REPLACE_CALL,
          callOwner = K2G.class, call = "aw_()LLJt;", occurrence = 1, id = "list-missing-item")
    public static LJt listedName(K2G contents) {
        return contents == null ? null : contents.aw_();
    }

    @Hook(target = FB1.class, method = "cfM(Lcom/bitwig/flt/document/core/master/device/hgq;)V", at = At.REPLACE_CALL,
          callOwner = LJt.class, call = "f_()Ljava/lang/String;", occurrence = 1, id = "list-missing-item-name")
    public static String listedText(LJt name) {
        return name == null ? MISSING : name.f_();
    }

    /** Expand a modulator: the parameter that expands it. */
    @Hook(target = Dh2.class, method = "cfM(Lcom/bitwig/flt/document/core/master/device/tad;)Z", at = At.REPLACE_CALL,
          callOwner = CcL.class, call = "Coi()LFot;", occurrence = 1, id = "expand-missing-modulator-1")
    public static Fot expander(CcL contents) {
        return contents == null ? null : contents.Coi();
    }

    @Hook(target = Dh2.class, method = "cfM(ZLcom/bitwig/flt/document/core/master/device/tad;)V", at = At.REPLACE_CALL,
          callOwner = CcL.class, call = "Coi()LFot;", occurrence = 1, id = "expand-missing-modulator-2")
    public static Fot expander2(CcL contents) {
        return contents == null ? null : contents.Coi();
    }

    /** An atom of a modulator asks its device's contents a question; the device can be the missing one. */
    @Hook(target = W2w.class, method = "Ucl()Z", at = At.REPLACE_CALL, callOwner = Mwz.class, call = "aP_()Z",
          occurrence = 1, id = "modulator-on-missing-device")
    public static boolean deviceAnswer(Mwz contents) {
        return contents != null && contents.aP_();
    }

    // A controller's own display (device tiles).

    @Hook(target = bns.class, method = "UNj(Ljsd;)V", at = At.REPLACE_CALL, callOwner = bns.class,
          call = "TMF(Ljsd;)Ldve;", occurrence = 1, id = "display-missing-device-1")
    public static dve displayTile(bns tile, jsd device) {
        return device.OzW() == null ? dut.TMF(MISSING) : tile.TMF(device); // OzW(): the contents
    }

    @Hook(target = bna.class, method = "MRY(Ljsd;LbnK;)V", at = At.REPLACE_CALL, callOwner = bna.class,
          call = "Dah()Ldve;", occurrence = 1, id = "display-missing-device-2")
    public static dve displayTile2(bna tile) {
        return tile.BBT().OzW() == null ? dut.TMF(MISSING) : tile.Dah(); // BBT(): the tile's device
    }

    // What the user sees in the item's place: "Missing: <name>", where Bitwig says "no panel".

    @Hook(target = DyG.class, method = "cfM(LQvs;)Ldve;", at = At.WRAP_RETURN, allReturns = true, id = "name-missing-module")
    public static dve modulePanel(@Return dve panel, @Arg(0) Qvs module) {
        return named(panel, module);
    }

    @Hook(target = nDD.class, method = "cfM(LgvB;)Ldve;", at = At.WRAP_RETURN, allReturns = true, id = "name-missing-modulator")
    public static dve modulatorSlot(@Return dve panel, @Arg(0) gvB modulator) {
        return named(panel, modulator);
    }

    @Hook(target = wQh.class, method = "Hnt(Lg1C;)Ldve;", at = At.WRAP_RETURN, allReturns = true, id = "name-missing-modulator-panel")
    public static dve modulatorPanel(@Return dve panel, @Arg(0) g1C modulator) {
        return named(panel, modulator);
    }

    private static dve named(dve panel, Object item) {
        try {
            if (!MissingItems.isMissing(item)) return panel;
            String name = MissingItems.nameOf(item);
            return dut.TMF(name == null ? MISSING : MISSING + ": " + name);
        } catch (Throwable t) {
            return panel;
        }
    }

    // An item is loaded from its saved record when its project, track or preset opens. Bitwig logs a file it can't find
    // and goes on; the user is told here.

    @Hook(target = tad.class, method = "FFu()V", at = At.BEFORE_RETURN, id = "report-missing-modulator")
    public static void modulatorLoaded(@This tad modulator) {
        MissingItems.loaded("modulator", modulator);
    }

    @Hook(target = rSf.class, method = "AeR()V", at = At.BEFORE_RETURN, id = "report-missing-module")
    public static void moduleLoaded(@This rSf module) {
        MissingItems.loaded("Grid module", module);
    }

    @Hook(target = AxS.class, method = "LKb()V", at = At.BEFORE_RETURN, id = "report-missing-device")
    public static void deviceLoaded(@This AxS device) {
        MissingItems.loaded("device", device);
    }

    // Modulations of a module or modulator onto its own parameters (OwnModulations). JXO: a module's or modulator's base class.
    // cfM(item, index): every one put into a Grid or device; cfM(item, index, for good): every one taken out; both also for
    // Undo and Redo.

    @Hook(target = IcG.class, method = "cfM(Lcom/bitwig/flt/document/core/master/device/JXO;I)V", at = At.ENTRY, id = "own-modulations-module-in")
    public static void moduleGoingIn(@Arg(0) Object module) {
        OwnModulations.lift(module);
    }

    @Hook(target = IcG.class, method = "cfM(Lcom/bitwig/flt/document/core/master/device/JXO;I)V", at = At.BEFORE_RETURN, allReturns = true,
          id = "own-modulations-module-is-in") // allReturns: 6.1.10 no longer holds the module at its return
    public static void moduleIsIn(@Arg(0) Object module) {
        OwnModulations.back(module);
    }

    @Hook(target = IcG.class, method = "cfM(Lcom/bitwig/flt/document/core/master/device/JXO;IZ)V", at = At.ENTRY, id = "own-modulations-module-out")
    public static void moduleGoingOut(@Arg(0) Object module, @Arg(2) boolean forGood) {
        OwnModulations.off(module, forGood);
    }

    @Hook(target = nZA.class, method = "cfM(Lcom/bitwig/flt/document/core/master/device/JXO;I)V", at = At.ENTRY, id = "own-modulations-modulator-in")
    public static void modulatorGoingIn(@Arg(0) Object modulator) {
        OwnModulations.lift(modulator);
    }

    @Hook(target = nZA.class, method = "cfM(Lcom/bitwig/flt/document/core/master/device/JXO;I)V", at = At.BEFORE_RETURN, allReturns = true,
          id = "own-modulations-modulator-is-in")
    public static void modulatorIsIn(@Arg(0) Object modulator) {
        OwnModulations.back(modulator);
    }

    @Hook(target = nZA.class, method = "cfM(Lcom/bitwig/flt/document/core/master/device/JXO;IZ)V", at = At.ENTRY, id = "own-modulations-modulator-out")
    public static void modulatorGoingOut(@Arg(0) Object modulator, @Arg(2) boolean forGood) {
        OwnModulations.off(modulator, forGood);
    }

    // One made from its file gets the modulations the file names (MRY(contents): made from them); one given a saved state
    // (cfM(record, options)) doesn't; a copy (hgq.b_(other): becomes a copy of it) is as what it is a copy of.

    @Hook(target = rSf.class, method = "MRY(Lcom/bitwig/flt/document/core/master/device/hpW;)V", at = At.BEFORE_RETURN, allReturns = true,
          id = "own-modulations-module-made")
    public static void moduleMade(@This Object module) {
        OwnModulations.made(module);
    }

    @Hook(target = rSf.class, method = "cfM(LXk3;LpZk;)V", at = At.ENTRY, id = "own-modulations-module-loaded")
    public static void moduleGivenState(@This Object module) {
        OwnModulations.loaded(module);
    }

    @Hook(target = tad.class, method = "MRY(Lcom/bitwig/flt/document/core/master/device/CcL;)V", at = At.BEFORE_RETURN, allReturns = true,
          id = "own-modulations-modulator-made")
    public static void modulatorMade(@This Object modulator) {
        OwnModulations.made(modulator);
    }

    @Hook(target = tad.class, method = "cfM(LXk3;LpZk;)V", at = At.ENTRY, id = "own-modulations-modulator-loaded")
    public static void modulatorGivenState(@This Object modulator) {
        OwnModulations.loaded(modulator);
    }

    @Hook(target = com.bitwig.flt.document.core.master.device.hgq.class, method = "b_(Lcom/bitwig/ramona/core/oDc;)V", at = At.BEFORE_RETURN,
          allReturns = true, id = "own-modulations-copied") // hgq: what devices, modules and modulators are
    public static void copied(@This Object copy, @Arg(0) Object of) {
        OwnModulations.copied(of, copy);
    }
}

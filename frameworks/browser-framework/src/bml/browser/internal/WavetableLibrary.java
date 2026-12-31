package bml.browser.internal;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.CRC32;

import bitwig.obf.CH; // a browser result
import bitwig.obf.EE; // Bitwig's library, with every location in it
import bitwig.obf.EO; // a library's own property for its locations
import bitwig.obf.EX; // a location
import bitwig.obf.Fq; // the library's surroundings: its UI thread, its index folder
import bitwig.obf.GK; // a collection, such as the favourites
import bitwig.obf.IA; // a location the user adds
import bitwig.obf.Ihc; // a running search
import bitwig.obf.MB; // one index of a location
import bitwig.obf.Mv; // a wavetable, as a browser result
import bitwig.obf.Ngc; // an index file
import bitwig.obf.PIR; // how a reader of an index goes on
import bitwig.obf.Ph; // the reader of an index's entries as results
import bitwig.obf.Pi; // what an index holds: a file kind and its file types
import bitwig.obf.Qt; // the reader of an index of wavetables
import bitwig.obf.RqD; // what an index keeps about a file
import bitwig.obf.SbG; // a file type
import bitwig.obf.Wix; // a search
import bitwig.obf.YBi; // a path
import bitwig.obf.j2r; // the search that finds everything
import bitwig.obf.pAe; // a reader of an index's entries
import bitwig.obf.qD; // a file kind
import bitwig.obf.sTA; // what gets an index's entries
import bitwig.obf.vyp; // what a file's folder says about it
import bml.browser.WavetableFolders;
import com.bitwig.base.io.z2y; // a file, or a file in a package
import com.bitwig.base.platform.NativeMemoryBlock;
import com.bitwig.flt.document.file.OCK; // who asked for a file's details
import com.bitwig.flt.library.metadata.master.TGA; // a wavetable's details: category, frame size, number of frames
import com.bitwig.flt.library.metadata.reader.XZh; // reads them from a wavetable file
import bitwig.obf.dfb; // the property of an owner that a part is in
import com.bitwig.ramona.core.oDc; // an owner of parts

/**
 * One mod's wavetable folders. Each is a location of Bitwig's own class for a folder the user adds ({@code IA}), put in the
 * library directly and not in the user's list of locations, with one index: .wav files as wavetables. Bitwig's own indexing
 * thread, folder watcher and search do the rest.
 *
 * <p>Two things differ from Bitwig's own locations. Its index and state files go in the mod's folder ({@link #indexFolder}),
 * and it answers a browser that asks for its kinds only when that browser shows wavetables alone.
 */
final class WavetableLibrary implements WavetableFolders {
    private static final List<WavetableLibrary> ALL = new CopyOnWriteArrayList<>();
    /** Set while one of our locations works out where its files go. */
    private static final ThreadLocal<File> INDEX_FOLDER = new ThreadLocal<>();
    private static final Pattern OURS = Pattern.compile("[0-9A-Fa-f]{32}-patchbay-wavetables\\.index(\\.new|\\.words)?|[0-9A-Fa-f]{32}-state");

    private final String modId;
    private final Path store;
    private final Check check;
    private final Map<Path, Place> open = new ConcurrentHashMap<>();
    private final List<Consumer<Path>> listeners = new CopyOnWriteArrayList<>();
    private Wavs wavs;

    WavetableLibrary(String modId, Path store, Check check) {
        this.modId = modId;
        this.store = store.toAbsolutePath().normalize();
        this.check = check;
        ALL.add(this);
    }

    // What the hooks ask

    /** Bitwig's index folder, or the mod's for one of its folders. */
    static File indexFolder(File bitwigs) {
        File ours = INDEX_FOLDER.get();
        return ours != null ? ours : bitwigs;
    }

    /** The open wavetable folder a .wav is in, or null. */
    private static Place placeOf(File file) {
        if (file == null || !file.getName().regionMatches(true, file.getName().length() - 4, ".wav", 0, 4)) return null;
        for (WavetableLibrary library : ALL) for (Place p : library.open.values()) if (p.Hnt(file)) return p;   // Hnt(File): it is in the location
        return null;
    }

    static boolean lists(File file) { return placeOf(file) != null; }

    /**
     * The result a browser of wavetables looks for in its list, for a file already loaded: Bitwig goes by the file's type, so
     * a .wav is a sample to it, and by the first location the file is in, which can be one of its own around ours.
     */
    static CH result(CH bitwigs, z2y loaded) {
        Place place = bitwigs instanceof Mv ? null : placeOf(loaded.cfM());
        if (place == null) return bitwigs;
        return Mv.cfM(place, place.FzB(loaded.cfM().getParentFile()), loaded.IwV());   // FzB(File): the path inside it; IwV(): the file's name
    }

    /**
     * A wavetable's category: the name of the folder it is in, as for Bitwig's own. Bitwig's paths begin inside the location,
     * so a file directly in the chosen folder has none there; this is the name on the disk.
     */
    static String category(File file) { return name(file.getParentFile()); }

    private static String name(File folder) { return folder.getName().isEmpty() ? folder.getPath() : folder.getName(); }   // a drive has no name

    static boolean isOurs(CH result) { return result instanceof Mv && result.QNk() instanceof Place; }   // QNk(): its location

    /**
     * Gives {@code asker} a wavetable's details, on the UI thread, as Bitwig reads them for a .wt. Its reader takes a .wav
     * too, and gives the frame size the file loads with.
     */
    static void readDetails(z2y file, OCK asker) {
        Thread.ofPlatform().daemon().name("Patchbay wavetable details").start(() -> {
            TGA details = null;
            Exception failed = null;
            try {
                details = XZh.cfM().cfM(file);
            } catch (Exception e) {
                failed = e;
            }
            TGA read = details;
            Exception why = failed;
            Fq.cfM((Runnable) () -> {
                if (read != null) asker.cfM(read, file);
                else asker.cfM(file, why);
            });
        });
    }

    // WavetableFolders

    @Override public int count(Path folder) {
        Path at = at(folder);
        Place live = open.get(at);
        if (live != null) return entries(live);
        try {
            Place probe = new Place(this, at, true);
            try {
                File index = probe.index();
                if (index == null || !index.isFile() || probe.broken || !wordsStand(index.toPath())) return -1;
                int n = entries(probe);
                return index.isFile() && !probe.broken ? n : -1;   // Bitwig deletes an index it can't read to its end
            } finally {
                probe.shut();
            }
        } catch (Throwable t) {
            State.LOG.log(modId + ": the index of " + at + " can't be read", t);
            return -1;
        }
    }

    @Override public Path damagedList() {
        for (File list : lists()) if (WordList.damaged(list)) return list.toPath();
        return null;
    }

    @Override public void open(Path folder) {
        Path at = at(folder);
        Path damaged = damagedList();
        if (damaged != null) {
            State.LOG.log(modId + ": " + at + " isn't listed: " + damaged + " is damaged");
            return;
        }
        boolean usable = open.containsKey(at) || count(at) >= 0;
        Fq.cfM((Runnable) () -> {   // on the UI thread
            if (open.containsKey(at)) return;
            try {
                if (!usable) forget(at);
                Files.createDirectories(store);
                Place place = new Place(this, at, false);
                EE library = EE.UNj();
                place.join(library);
                open.put(at, place);
                collectionsChanged(library);
                State.LOG.log(modId + ": lists wavetables in " + at + (usable ? "" : ", to be indexed"));
            } catch (Throwable t) {
                State.LOG.log(modId + ": " + at + " can't be listed", t);
            }
        });
    }

    @Override public void close(Path folder, boolean forget) {
        Path at = at(folder);
        Fq.cfM((Runnable) () -> {
            Place place = open.remove(at);
            try {
                if (place != null) {
                    place.leave();
                    collectionsChanged(EE.UNj());
                }
            } catch (Throwable t) {
                State.LOG.log(modId + ": closing " + at + " failed", t);
            }
            if (forget) Thread.ofPlatform().daemon().name("Patchbay wavetable index").start(() -> forget(at));
        });
    }

    @Override public boolean isOpen(Path folder) { return open.containsKey(at(folder)); }

    @Override public void onIndexed(Consumer<Path> listener) { listeners.add(listener); }

    /** Favourites and collections work out once which kinds they hold; a file in the folder now counts as another. */
    private static void collectionsChanged(EE library) {
        for (Object collection : library.Bpn()) ((GK) collection).iHb = null;   // worked out again when asked for
        if (library.MJs() != null) library.MJs().iHb = null;   // MJs(): the favourites
    }

    /** What the browser calls the folder: its name, with the one it is in when another open folder has the same name. */
    private String title(Path at) {
        String name = name(at.toFile());
        for (Path other : open.keySet())
            if (!other.equals(at) && at.getParent() != null && name(other.toFile()).equalsIgnoreCase(name)) return name + " (" + name(at.getParent().toFile()) + ")";
        return name;
    }

    private static Path at(Path folder) { return folder.toAbsolutePath().normalize(); }

    private synchronized Wavs wavs() {
        if (wavs == null) wavs = new Wavs(check);
        return wavs;
    }

    private void indexed(Place place) {
        Thread.ofPlatform().daemon().name("Patchbay wavetable index").start(() -> noteWords(place.index()));
        for (Consumer<Path> listener : listeners) {
            try {
                listener.accept(place.at);
            } catch (Throwable t) {
                State.LOG.log(modId + ": a listener failed", t);
            }
        }
    }

    // The files in the mod's folder

    /** Deletes what is kept for a folder. Bitwig may still be letting go of the files, so it tries for a while. */
    private void forget(Path at) {
        if (open.containsKey(at)) return;
        try {
            Place probe = new Place(this, at, true);
            File index = probe.index();
            probe.shut();
            if (index == null) return;
            String key = index.getName().substring(0, 32);
            for (int i = 0; i < 20; i++) {
                boolean left = false;
                try (DirectoryStream<Path> files = Files.newDirectoryStream(store, key + "-*")) {
                    for (Path f : files) if (OURS.matcher(f.getFileName().toString()).matches()) left |= !delete(f);
                } catch (java.nio.file.NoSuchFileException none) {
                    return;
                }
                if (!left) return;
                if (Fq.FzB()) break;   // FzB(): on the UI thread, which doesn't wait
                Thread.sleep(250);
            }
            State.LOG.log(modId + ": some of the index of " + at + " is still in use and stays in " + store);
        } catch (Throwable t) {
            State.LOG.log(modId + ": deleting the index of " + at + " failed", t);
        }
    }

    private static boolean delete(Path f) {
        try {
            if (Files.isDirectory(f)) {   // the state: a folder of plain files
                try (Stream<Path> in = Files.walk(f)) {
                    for (Path p : in.sorted(java.util.Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);
                }
            } else {
                Files.deleteIfExists(f);
            }
            return true;
        } catch (IOException busy) {
            return false;
        }
    }

    /**
     * An index holds places in Bitwig's lists of words and folder names, not the words. When Bitwig starts a list again (it
     * was deleted or damaged), every index finds the wrong files. So the lists' lengths and checksums are kept beside ours:
     * Bitwig only ever adds to them, so the same beginning means the same words.
     */
    private static void noteWords(File index) {
        if (index == null) return;
        try {
            StringBuilder out = new StringBuilder();
            for (File list : lists()) out.append(list.length()).append(' ').append(sum(list, list.length())).append('\n');
            Files.writeString(index.toPath().resolveSibling(index.getName() + ".words"), out);
        } catch (Throwable t) {
            State.LOG.log("noting Bitwig's word lists failed", t);
        }
    }

    private static boolean wordsStand(Path index) throws IOException {
        Path note = index.resolveSibling(index.getFileName() + ".words");
        if (!Files.isRegularFile(note)) return false;   // Bitwig closed before it had finished
        List<String> lines = Files.readAllLines(note);
        List<File> lists = lists();
        if (lines.size() != lists.size()) return false;
        for (int i = 0; i < lines.size(); i++) {
            String[] was = lines.get(i).split(" ");
            if (was.length != 2 || !was[0].matches("\\d{1,18}") || lists.get(i).length() < Long.parseLong(was[0]) || !sum(lists.get(i), Long.parseLong(was[0])).equals(was[1])) return false;
        }
        return true;
    }

    private static List<File> lists() {
        File folder = Fq.hUR();   // Bitwig's index folder
        return List.of(new File(folder, "file-name-words.ids"), new File(folder, "categories.ids"));
    }

    private static String sum(File file, long length) throws IOException {
        CRC32 crc = new CRC32();
        if (length > 0) try (InputStream in = Files.newInputStream(file.toPath())) {
            byte[] block = new byte[65536];
            for (long left = length; left > 0; ) {
                int n = in.read(block, 0, (int) Math.min(left, block.length));
                if (n < 0) break;
                crc.update(block, 0, n);
                left -= n;
            }
        }
        return Long.toHexString(crc.getValue());
    }

    // Bitwig's classes

    private static int entries(Place place) {
        int n = 0;
        for (Object index : place.NC()) n += entries((MB) index);   // NC(): its indexes
        return n;
    }

    private static int entries(MB index) {
        Wix search = new Wix();
        search.cfM(index);
        Counter counter = new Counter();
        search.cfM(j2r.cfM(), counter);
        return counter.files;
    }

    private static final class Counter implements sTA {
        int files;
        @Override public void cfM(Ihc search) { }
        @Override public sTA cfM(pAe reader) { return this; }
        @Override public PIR cfM() { return PIR.cfM; }   // a folder: go on
        @Override public PIR MRY() { files++; return PIR.cfM; }   // a file
        @Override public PIR Hnt() { return PIR.cfM; }
        @Override public void FzB() { }
        @Override public void IwV() { }
        @Override public void UNj() { }
        @Override public void hUR() { }
    }

    /** What the index holds: Bitwig's own type for .wav, as the kind wavetables, with the folder's name as the category. */
    private static final class Wavs extends Pi {
        private final Check check;

        Wavs(Check check) {
            super("patchbay-wavetables", 0x50425754, 2);   // its name in the files, "PBWT", our version: an index of another one is made again
            this.check = check;
            cfM();
        }

        @Override public qD ucQ() { return qD.iHb; }   // wavetables
        @Override @SuppressWarnings({"unchecked", "rawtypes"}) public void cfM(Collection types) { types.add(SbG.cfM("wav")); }
        @Override public Ph MRY(Ngc index, NativeMemoryBlock entries) { return new Qt((MB) index, entries); }
        @Override public boolean fJR() { return true; }   // each file is asked about: IwV
        @Override public boolean cfM(Object about) { return about instanceof vyp && !(about instanceof LeftOut); }

        @Override public RqD IwV(YBi file) {
            try {
                if (!check.usable(file.vpw().toPath())) return new LeftOut();
            } catch (Throwable t) {
                return new LeftOut();
            }
            vyp about = new vyp();
            about.cfM(category(file.vpw()));
            return about;
        }
    }

    private static final class LeftOut extends vyp { }

    private static final class Place extends IA {
        /** It never joins the library: for reading an index, and for the names of its files. */
        final boolean probe;
        /** Bitwig found the index unusable. No initializer: set while the constructor runs. */
        boolean broken;
        final WavetableLibrary library;
        final Path at;

        Place(WavetableLibrary library, Path at, boolean probe) {
            this.probe = probe;
            this.library = library;
            this.at = at;
            File folder = at.toFile();
            MRY(library.title(at), "", folder, true, true, true, EE.UNj());
            begin();
        }

        void begin() {
            INDEX_FOLDER.set(library.store.toFile());
            try {
                H_();   // makes its indexes
            } finally {
                INDEX_FOLDER.remove();
            }
        }

        /** Into Bitwig's library, which starts to index and watch it. */
        void join(EE bitwigs) { cfM((dfb) EO.cfM.Ucl(), bitwigs); }

        /** Out of it again: Bitwig stops watching and closes the index. */
        void leave() { cfM((dfb) null, (oDc) null); }

        File index() { return NC().isEmpty() ? null : ((MB) NC().get(0)).cfM(); }

        @Override public void lYc() { cfM(library.wavs()); }

        /** Whether it has any of the kinds a browser shows: only for wavetables alone. */
        @Override @SuppressWarnings("rawtypes") public boolean cfM(Collection kinds) { return kinds.size() == 1 && kinds.contains(qD.iHb); }

        /** The file isn't an index of ours. */
        @Override public void fFs() {
            broken = true;
            if (!probe) super.fFs();   // indexed again when it joins
        }

        /** Go through the folder again: also asked for when the index can't be read to its end. */
        @Override public void cfM(boolean everything, boolean later) {
            if (probe) broken = true;
            else super.cfM(everything, later);
        }

        /** An index was written; {@code finished}: the last time for now. */
        @Override public void cfM(MB index, boolean finished) {
            if (probe) return;
            super.cfM(index, finished);
            if (finished) Fq.cfM((Runnable) () -> {
                if (library.open.get(at) == this) library.indexed(this);
            });
        }

        /** Lets go of the index file. */
        void shut() throws IOException {
            for (Object index : NC()) ((MB) index).FzB();
        }
    }
}

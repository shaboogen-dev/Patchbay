package bml.browser;

import java.nio.file.Path;
import java.util.function.Consumer;

/**
 * Folders whose .wav files Bitwig's browsers list as wavetables ({@link Browser#wavetableFolders}). The files stay where
 * they are. They show only while a browser shows wavetables and nothing else: in the pop-up browser of a wavetable
 * display, and in the side browser with Wavetables chosen under BY KIND, never under Everything.
 *
 * <p>Bitwig indexes, searches and watches the folders with its own code: new and removed files are picked up as in its own
 * locations. They aren't among those locations: nothing is added to its settings, and without the mod they are gone. The
 * indexes are kept in the folder the mod gives. Bitwig adds the words of the files' names to its own word list, as for any
 * location.
 *
 * <p>A file's category is the name of the folder it is directly in, as in Bitwig's own library.
 *
 * <p>Every method can be called from any thread.
 */
public interface WavetableFolders {
    /** Says which files can be used. Bitwig asks on its indexing thread, once for each new or changed file: answer fast. */
    @FunctionalInterface
    interface Check {
        /** False leaves the file out. Anything it throws does too. */
        boolean usable(Path file) throws Exception;
    }

    /**
     * How many files the folder's index lists, or -1 when there is none that can be used: never made, damaged, or made
     * with words Bitwig no longer has. Reads the whole index (about 0.2 s for 200,000 files), so not on the UI thread.
     */
    int count(Path folder);

    /**
     * The one of Bitwig's two shared word lists that is damaged, or null: a crash while Bitwig was adding a word can leave
     * half of it. Words added after that make Bitwig throw the list away at its next start, and searching by name then
     * fails in every location. Only reads; takes some milliseconds, and up to half a second when a list looks damaged, so
     * not on the UI thread. {@link #open} lists nothing while a list is damaged.
     */
    Path damagedList();

    /**
     * Lists the folder. With a usable index its files show at once, and Bitwig looks for changes; without one, Bitwig
     * indexes it. An index that can't be used is deleted first ({@link #count} says so). A folder that isn't there is
     * listed once it is. Nothing happens when it is open already.
     */
    void open(Path folder);

    /** Stops listing the folder. {@code forget} also deletes its index; the folder itself is never touched. */
    void close(Path folder, boolean forget);

    /** Whether the folder is open. */
    boolean isOpen(Path folder);

    /** {@code listener} gets a folder each time Bitwig has finished going through it, on the UI thread. */
    void onIndexed(Consumer<Path> listener);
}

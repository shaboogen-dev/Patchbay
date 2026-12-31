package bml.preferences;

import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * A declared list of folders, as Bitwig's Locations page shows its own: each folder with a button
 * that removes it, and a button that adds one with Bitwig's folder chooser.
 */
public interface FolderList {
    /** Required. The section it appears in. */
    FolderList in(Section section);

    /**
     * Required. Reads and writes the mod's folders, in order. The setter gets the whole new list
     * after a folder is added (at the end) or removed. A folder already in the list isn't added twice.
     */
    FolderList value(Supplier<List<Path>> get, Consumer<List<Path>> set);
}

package bml.browser;

import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * Bitwig's library, for a mod that has no browser view: the same listing a view's
 * {@link Panel#listLibrary} gives, with no registration needed.
 */
public final class BitwigLibrary {
    private BitwigLibrary() {
    }

    /**
     * Every item of the given kinds ({@code "plugins"} for every VST2, VST3 and CLAP plug-in Bitwig's
     * plug-in scan found, {@code "devices"}, or file kinds), at most {@code limit}, in every place
     * Bitwig's library indexes. The query runs on the library's thread; the list arrives once, on
     * Bitwig's UI thread, unless {@code cancelled} says true by then (it may be null).
     */
    public static void list(Set<String> kinds, int limit, BooleanSupplier cancelled, Consumer<List<IndexHit>> results) {
        bml.browser.internal.LibraryList.list(kinds, limit, cancelled, results);
    }
}

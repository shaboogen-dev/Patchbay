package bml.browser.internal;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import bitwig.obf.CH; // a library result
import bitwig.obf.EE; // the library
import bitwig.obf.FB; // the library's kinds and queries
import bitwig.obf.M22; // a library query
import bitwig.obf.Wix; // a set of library sources
import bitwig.obf.dpN; // Bitwig's UI event loop
import bitwig.obf.kyI; // a query's parse problems
import bitwig.obf.qD; // a library kind
import bml.browser.IndexHit;

/**
 * {@link bml.browser.BitwigLibrary#list}: Bitwig's whole library of the given kinds, without a browser
 * panel, as a panel's {@code listLibrary} lists it. The query runs on the library's thread and the hits
 * arrive once, on the UI thread.
 */
public final class LibraryList {
    private LibraryList() {
    }

    @SuppressWarnings("rawtypes")
    public static void list(Set<String> kinds, int limit, BooleanSupplier cancelled, Consumer<List<IndexHit>> results) {
        try {
            EnumSet wanted = kinds == null ? EnumSet.noneOf(qD.class) : Library.kinds(kinds);
            if (wanted.isEmpty() || limit <= 0) {
                deliver(Collections.emptyList(), cancelled, results);
                return;
            }
            EE library = EE.UNj();
            library.cfM(() -> { // on the library's thread
                List<IndexHit> hits = new ArrayList<>();
                long started = System.nanoTime();
                try {
                    kyI problems = new kyI();
                    M22 query = FB.cfM("", wanted, problems); // every item of the kinds
                    IndexCollector collector = new IndexCollector(limit);
                    Wix sources = Library.sources(library, wanted, true); // every place the library indexes
                    sources.cfM(query, collector);
                    for (CH result : collector.found()) {
                        IndexHit hit = Library.hit(result);
                        if (hit != null) hits.add(hit);
                    }
                } catch (Throwable t) {
                    State.LOG.log("library list: the query failed", t);
                    hits.clear();
                }
                State.LOG.log("library list: kinds " + kinds + ", " + hits.size() + " items (limit " + limit + "), "
                        + (System.nanoTime() - started) / 1_000_000 + " ms");
                deliver(hits, cancelled, results);
            });
        } catch (Throwable t) {
            State.LOG.log("library list: starting the query failed", t);
            deliver(Collections.emptyList(), cancelled, results);
        }
    }

    private static void deliver(List<IndexHit> hits, BooleanSupplier cancelled, Consumer<List<IndexHit>> results) {
        List<IndexHit> copy = List.copyOf(hits);
        dpN.TVZ().asyncExec(() -> {
            try {
                if (results == null || (cancelled != null && cancelled.getAsBoolean())) return;
                results.accept(copy);
            } catch (Throwable t) {
                State.LOG.log("library list: the caller failed with the results", t);
            }
        });
    }
}

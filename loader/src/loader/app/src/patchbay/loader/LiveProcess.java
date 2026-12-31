package patchbay.loader;

import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Whether a process still runs. On Windows, one that has ended can stay listed, with no threads, while something
 * (a driver, another program) still holds on to it, and {@link ProcessHandle#isAlive} says true for it. After a
 * forced quit that kept Patchbay from starting Bitwig again.
 */
final class LiveProcess {
    private LiveProcess() {}

    /** The running process with this PID; empty when there is none, or only what Windows still lists of one that has ended. */
    static Optional<ProcessHandle> find(long pid) {
        return ProcessHandle.of(pid).filter(LiveProcess::running);
    }

    static boolean running(ProcessHandle ph) {
        if (!ph.isAlive()) return false;
        // Windows names the program of every process that runs, a hung or only just started one included, and not of
        // one that has ended. So only a nameless one is asked about, by waiting for its exit: that is immediate for
        // one that has ended, and one that hasn't by then counts as running.
        if (!BmlPaths.WINDOWS || ph.info().command().isPresent()) return true;
        try {
            ph.onExit().get(500, TimeUnit.MILLISECONDS);
            return false;
        } catch (TimeoutException stillRunning) {
            return true;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return true;
        } catch (Exception unknown) {
            return true;
        }
    }
}

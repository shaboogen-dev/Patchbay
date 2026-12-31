package patchbay.loader;

import java.nio.file.*;

/**
 * smoke_dead_bitwig.py's helper, compiled against the release's patchbay.jar:
 *   record ROOT PID   records PID as this install's running Bitwig, as Load does
 *   check ROOT PID    prints what Patchbay makes of it: session=, install=, listed= and exit= (true: running)
 */
final class DeadBitwigDriver {
    public static void main(String[] a) throws Exception {
        BmlPaths p = new BmlPaths(Path.of(a[1]));
        long pid = Long.parseLong(a[2]);
        if (a[0].equals("record")) {
            SessionInfo s = new SessionInfo();
            s.id = "smoke-session"; s.mode = "modded"; s.pid = pid; s.status = "running";
            s.captureProcessIdentity();
            if (s.processStartEpochMs <= 0) throw new IllegalStateException("no start time for " + pid);
            Files.createDirectories(p.stateDir);
            s.save(p.currentSessionFile);
            return;
        }
        PlatformOps ops = PlatformOps.detect();
        System.out.println("session=" + (Files.exists(p.currentSessionFile) && SessionInfo.load(p.currentSessionFile).processAlive())
            + " install=" + InstallBitwig.running(p.root, ops).isPresent()
            + " listed=" + ops.listBitwigPids().contains(pid)
            + " exit=" + !ops.waitForExit(pid, java.time.Duration.ofMillis(300)));
    }
}

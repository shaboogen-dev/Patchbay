package patchbay.loader;

import java.nio.file.*;
import java.time.Instant;
import java.util.*;

/**
 * This install's own Bitwig, told apart from any other Bitwig on the computer (stock, or started by another
 * Patchbay install). Only this install's Bitwig loaded this install's prepared runtime, so only it stops a
 * preparation, a Load or an update of this install; another Bitwig doesn't.
 *
 * <p>It is the Bitwig of the session Patchbay recorded ({@code state/current-session.properties}, checked against
 * the process's start time), or the Bitwig whose PID this install's agent launcher wrote
 * ({@code loader/jvmti/active-session.txt}, for a launch made by the script itself), when that process is
 * still a Bitwig started around the time the file was written.
 */
final class InstallBitwig {
    private InstallBitwig() {}

    /** How far before the agent's file a Bitwig it names may have started (the launcher waits up to 30 s for it). */
    static final long AGENT_START_BEFORE_MS = 120_000, AGENT_START_AFTER_MS = 5_000;

    /** The PID of this install's running Bitwig, if any. A file that can't be read counts as no session. */
    static OptionalLong running(Path root, PlatformOps platform) {
        Path state = root.resolve("state").resolve("current-session.properties");
        try {
            if (Files.isRegularFile(state)) {
                SessionInfo s = SessionInfo.load(state);
                if (s.processAlive()) return OptionalLong.of(s.pid);
            }
        } catch (Exception unreadable) { /* below */ }
        Path agent = root.resolve("loader").resolve("jvmti").resolve("active-session.txt");
        try {
            if (!Files.isRegularFile(agent)) return OptionalLong.empty();
            long pid = Long.parseLong(KeyValueFile.read(agent).getOrDefault("pid", "-1"));
            if (pid <= 0) return OptionalLong.empty();
            Optional<ProcessHandle> ph = LiveProcess.find(pid);
            if (ph.isEmpty()) return OptionalLong.empty();
            if (!platform.listBitwigPids().contains(pid)) return OptionalLong.empty();
            long written = Files.getLastModifiedTime(agent).toMillis();
            Optional<Instant> start = ph.get().info().startInstant();
            if (start.isPresent()) {
                long t = start.get().toEpochMilli();
                if (t < written - AGENT_START_BEFORE_MS || t > written + AGENT_START_AFTER_MS) return OptionalLong.empty();
            }
            return OptionalLong.of(pid);
        } catch (Exception unreadable) {
            return OptionalLong.empty();
        }
    }
}

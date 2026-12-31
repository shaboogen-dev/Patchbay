package dev.bitwigre.bml;

import java.nio.file.Path;
import java.time.Duration;

/**
 * Runs the accepted dev.38 updater's own code (compiled against and run from a copy of dev.38's bml-control.jar):
 * stage the downloaded release ZIP into update/ready, then the helper's swap and reopen, exactly as dev.38's
 * helper does after Install Now, with "Bitwig running" answered false (the user's Bitwig may be open).
 * It stays in dev.38's package (dev.bitwigre.bml), not Patchbay's: it uses dev.38's package-private updater classes.
 *   java -cp "<copy of dev.38 jar>;<classes>" dev.bitwigre.bml.Dev38UpdateDriver <install> <release ZIP>
 */
public final class Dev38UpdateDriver {
    public static void main(String[] args) throws Exception {
        PatchbayUpdate u = new PatchbayUpdate(Path.of(args[0]));
        String staged = u.stage(Path.of(args[1]));
        System.out.println("STAGED " + staged + " ready=" + u.readyVersion());
        PatchbayUpdate.Outcome o = PatchbayUpdate.helper(u, PatchbayUpdate.READY, true, () -> false, Duration.ofMillis(200), u::relaunch);
        System.out.println("OUTCOME " + (o == null ? "null" : o.kind() + " " + o.from() + " -> " + o.version() + ": " + o.message()));
    }
}

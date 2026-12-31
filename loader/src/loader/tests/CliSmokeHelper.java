package patchbay.loader;

import java.nio.file.*;
import java.util.*;

/**
 * smoke_command_line.py's helper, compiled against the release's patchbay.jar:
 *   hold STATE LOCK       holds one of Patchbay's install locks (InstallLocks) until stdin closes; prints HELD
 *   session ROOT          records a running session for this process, as Load does, until stdin closes; prints READY
 */
final class CliSmokeHelper {
    public static void main(String[] a) throws Exception {
        switch(a[0]){
            case "hold"->{
                try(InstallLocks.Held h=InstallLocks.tryHold(Path.of(a[1]),a[2])){
                    if(h==null)throw new IllegalStateException("already held");
                    System.out.println("HELD");System.out.flush();
                    while(System.in.read()>=0){}
                }
            }
            case "session"->{
                BmlPaths p=new BmlPaths(Path.of(a[1]));
                SessionInfo s=new SessionInfo();
                s.id="smoke-session";s.mode="plain";s.pid=ProcessHandle.current().pid();s.status="running";s.modIds="alpha";s.traceEnabled=false;
                s.captureProcessIdentity();Files.createDirectories(p.stateDir);s.save(p.currentSessionFile);
                System.out.println("READY");System.out.flush();
                while(System.in.read()>=0){}
                Files.deleteIfExists(p.currentSessionFile);
            }
            default->throw new IllegalArgumentException(a[0]);
        }
    }

}

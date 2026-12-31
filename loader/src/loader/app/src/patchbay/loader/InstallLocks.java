package patchbay.loader;

import java.io.IOException;
import java.nio.channels.*;
import java.nio.file.*;

/**
 * Locks an install's Patchbay holds in its {@code state/} folder, so the window and the command line
 * know of each other: {@link #WINDOW} while the Patchbay window is open, {@link #PREPARE} while the
 * window or a command prepares mods. They are the operating system's file locks: a Patchbay that
 * closes or dies lets go of them, and the lock files themselves are never read.
 */
final class InstallLocks {
    private InstallLocks(){}

    static final String WINDOW="window.lock",PREPARE="prepare.lock";

    /** A lock this process holds until {@link #close} or until it exits. */
    static final class Held implements AutoCloseable {
        private final FileChannel channel;
        private final FileLock lock;
        private Held(FileChannel channel,FileLock lock){this.channel=channel;this.lock=lock;}
        @Override public void close(){
            try{lock.release();}catch(IOException ignored){}
            try{channel.close();}catch(IOException ignored){}
        }
    }

    /** Takes the lock, or returns null when another Patchbay (or this one) holds it. */
    static Held tryHold(Path stateDir,String name) throws IOException {
        Files.createDirectories(stateDir);
        FileChannel channel=FileChannel.open(stateDir.resolve(name),StandardOpenOption.CREATE,StandardOpenOption.WRITE);
        try{
            FileLock lock=channel.tryLock();
            if(lock!=null)return new Held(channel,lock);
        }catch(OverlappingFileLockException heldHere){
            // this process holds it already
        }catch(IOException ex){
            channel.close();throw ex;
        }
        channel.close();
        return null;
    }

    /** Whether some Patchbay holds the lock now. */
    static boolean held(Path stateDir,String name){
        try(Held mine=tryHold(stateDir,name)){
            return mine==null;
        }catch(IOException cantTell){
            return false;
        }
    }
}

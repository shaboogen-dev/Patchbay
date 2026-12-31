package bml.browser.internal;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;

/**
 * Reads one of Bitwig's lists of words the way Bitwig does at its start, to see whether it is whole. Each word is its length
 * (four bytes; the top bit set: two bytes a character) and its characters. Bitwig only ever adds at the end.
 */
final class WordList {
    /** Bitwig takes a longer word for junk. */
    private static final int LONGEST = 1 << 24;

    private WordList() { }

    /** Bitwig may be adding a word right now, so what looks like half a word counts only when it stays. Never writes. */
    static boolean damaged(File list) {
        try {
            long before = -1;
            for (int i = 0; i < 5; i++) {
                if (!list.isFile()) return false;   // Bitwig makes it with its first word
                byte[] all = Files.readAllBytes(list.toPath());
                int end = whole(all);
                if (end == all.length) return false;
                if (before >= 0 && end != before) i = 0;   // it grew meanwhile: look again
                before = end;
                Thread.sleep(100);
            }
            return true;
        } catch (IOException e) {
            State.LOG.log(list + " can't be read: " + e);
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    /** Where the last whole word ends that Bitwig would read. */
    private static int whole(byte[] all) {
        ByteBuffer in = ByteBuffer.wrap(all);
        int end = 0;
        while (in.remaining() >= 4) {
            int head = in.getInt();
            int length = head & Integer.MAX_VALUE;
            boolean wide = head < 0;
            if (length == 0 || length > LONGEST || in.remaining() < (wide ? 2L * length : length)) return end;
            for (int i = 0; i < length; i++) if ((wide ? in.getShort() : in.get()) == 0) return end;
            end = in.position();
        }
        return end;
    }
}

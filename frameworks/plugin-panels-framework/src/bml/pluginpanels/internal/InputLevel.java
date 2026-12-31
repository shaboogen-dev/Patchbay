package bml.pluginpanels.internal;

import bitwig.obf.Xth; // a level meter's values (per channel)
import bitwig.obf.jsd; // a device in a device chain
import com.bitwig.flt.document.core.master.device.ISf; // a device chain (its devices and its own input meter)
import com.bitwig.flt.document.core.master.device.THR; // a meter holder (a device's or a chain's)
import com.bitwig.flt.document.core.master.device.xlG; // a device in a chain

/**
 * Where Bitwig already meters the audio going into a device. Nothing is added to the audio path: every
 * device has its own output meter ({@code output_meter}), and every device chain an input meter
 * ({@code input_meter}). A device's input is the output of the last active device before it with an
 * audio output, else, for the first, the input of its chain (a track's chain, or a layer's in an FX
 * Layer). A deactivated device passes its audio on, so it is stepped over. Read on Bitwig's UI thread.
 */
final class InputLevel {
    private InputLevel() {
    }

    /** The meter found, or null with why ("no input": the device takes no audio). */
    record Found(Xth meter, String why) {
    }

    static Found of(Object device) {
        if (!(device instanceof xlG d)) return new Found(null, "not in a device chain");
        if (!bool(d.tco(), true)) return new Found(null, "no input"); // has_audio_input: an instrument takes notes
        ISf chain = d.gIY(); // the chain the device is in
        if (chain == null) return new Found(null, "not in a device chain");
        int at = chain.cfM((jsd) d); // its place among the chain's devices
        for (int i = at - 1; i >= 0; i--) {
            xlG before = chain.E3(i);
            if (before == null) continue;
            if (!before.Bpn()) continue;                       // effective_active: off, so its audio passes through
            if (!bool(before.LXW(), true)) continue;           // has_audio_output: a note device
            Xth level = level(before.rLP());                   // its output meter
            if (level != null) return new Found(level, "");
        }
        Xth level = level(chain.QWG()); // the chain's own input meter
        return level == null ? new Found(null, "no input meter") : new Found(level, "");
    }

    private static Xth level(THR meter) {
        return meter == null ? null : meter.ODA();
    }

    private static boolean bool(com.bitwig.ramona.core.lBQ value, boolean fallback) {
        try {
            return value == null ? fallback : value.getBoolValue();
        } catch (Throwable t) {
            return fallback;
        }
    }
}

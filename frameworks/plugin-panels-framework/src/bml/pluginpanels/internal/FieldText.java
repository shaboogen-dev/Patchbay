package bml.pluginpanels.internal;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

import bitwig.obf.anX; // Bitwig's value-text converter for a plug-in parameter (asks the plug-in)
import bitwig.obf.dNe; // a field's converter between values and texts
import com.bitwig.flt.document.core.master.device.dKO; // a plug-in parameter, as stored

/**
 * What a {@link NumberField} shows and how typed text is read: the layout's format of the value
 * ({@code value_format}), else the plug-in's own text with the layout's prefix or suffix; typed text goes to
 * {@code typing} (the plug-in's converter, or {@link TypedEntry}).
 */
final class FieldText implements dNe {
    private final anX plugin;
    private final Layouts.Format format;
    private final dNe typing;

    FieldText(dKO stored, Layouts.Format format, dNe typing) {
        this.plugin = new anX(stored);
        this.format = format;
        this.typing = typing;
    }

    @Override
    @SuppressWarnings({"rawtypes", "unchecked"})
    public CompletionStage cfM(double value) {
        if (!format.kind().isEmpty()) return CompletableFuture.completedFuture(FormattedValue.text(format, value));
        return around(plugin.cfM(value));
    }

    @Override
    @SuppressWarnings({"rawtypes", "unchecked"})
    public CompletionStage cfM(double value, boolean a, boolean b) {
        if (!format.kind().isEmpty()) return CompletableFuture.completedFuture(FormattedValue.text(format, value));
        return around(plugin.cfM(value, a, b));
    }

    @Override
    public CompletionStage cfM(String text, double current) {
        return typing.cfM(text, current); // the value typed text means; NaN: dropped
    }

    /** The plug-in's text with the layout's prefix and suffix. */
    @SuppressWarnings({"rawtypes", "unchecked"})
    private CompletionStage around(CompletionStage text) {
        if (!format.changesText()) return text;
        return text.thenApply(t -> t == null || t.toString().isEmpty() ? t : format.around(t.toString()));
    }
}

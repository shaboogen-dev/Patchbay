package patchbay.loader;

import java.util.List;
import java.util.Map;
import javax.swing.InputMap;
import javax.swing.KeyStroke;
import javax.swing.UIManager;
import javax.swing.plaf.InputMapUIResource;
import javax.swing.text.DefaultEditorKit;

/**
 * The Mac's own shortcuts. The look and feel under Patchbay's controls (Metal) has Windows' on every platform:
 * Ctrl to copy and paste. Every text field, list and table takes its keys from these defaults, so this covers
 * them all, dialogs included. The Ctrl shortcuts keep working.
 */
final class MacKeys {
    private MacKeys(){}

    private static final List<String> TEXT=List.of("TextField","PasswordField","FormattedTextField","TextArea","TextPane","EditorPane");
    /** Cmd with the same letter does what Ctrl does here. */
    private static final String LETTERS="ACVX";
    private static final Map<String,String> MOVES=Map.ofEntries(
        Map.entry("meta LEFT",DefaultEditorKit.beginLineAction),Map.entry("shift meta LEFT",DefaultEditorKit.selectionBeginLineAction),
        Map.entry("meta RIGHT",DefaultEditorKit.endLineAction),Map.entry("shift meta RIGHT",DefaultEditorKit.selectionEndLineAction),
        Map.entry("meta UP",DefaultEditorKit.beginAction),Map.entry("shift meta UP",DefaultEditorKit.selectionBeginAction),
        Map.entry("meta DOWN",DefaultEditorKit.endAction),Map.entry("shift meta DOWN",DefaultEditorKit.selectionEndAction),
        Map.entry("alt LEFT",DefaultEditorKit.previousWordAction),Map.entry("shift alt LEFT",DefaultEditorKit.selectionPreviousWordAction),
        Map.entry("alt RIGHT",DefaultEditorKit.nextWordAction),Map.entry("shift alt RIGHT",DefaultEditorKit.selectionNextWordAction),
        Map.entry("alt BACK_SPACE",DefaultEditorKit.deletePrevWordAction),Map.entry("alt DELETE",DefaultEditorKit.deleteNextWordAction));

    /** Adds them to the look and feel's defaults: after it is set, before any window is made. */
    static void install(){
        for(String c:TEXT)add(c+".focusInputMap",MOVES);
        for(String key:List.of("List.focusInputMap","Table.ancestorInputMap","Tree.focusInputMap"))add(key,Map.of());
    }
    private static void add(String key,Map<String,String> more){
        if(!(UIManager.get(key) instanceof InputMap from))return;
        InputMap to=new InputMapUIResource();
        if(from.allKeys()!=null)for(KeyStroke k:from.allKeys())to.put(k,from.get(k));
        for(char c:LETTERS.toCharArray()){
            Object action=from.get(KeyStroke.getKeyStroke("ctrl "+c));
            if(action!=null)to.put(KeyStroke.getKeyStroke("meta "+c),action);
        }
        more.forEach((k,action)->to.put(KeyStroke.getKeyStroke(k),action));
        UIManager.put(key,to);
    }
}

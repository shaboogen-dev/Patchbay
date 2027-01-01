package patchbay.loader;

import java.awt.event.*;
import javax.swing.*;
import javax.swing.plaf.metal.MetalLookAndFeel;
import javax.swing.text.JTextComponent;

/**
 * The Mac's shortcuts (MacKeys), on any platform and without a window: key presses go through Swing's own bindings.
 * Copy, cut and paste are replaced by counters, so the clipboard is never read or written.
 *   java -Djava.awt.headless=true -cp patchbay.jar;tests patchbay.loader.MacKeysSmoke
 */
public class MacKeysSmoke {
    private static final int CMD=InputEvent.META_DOWN_MASK,CTRL=InputEvent.CTRL_DOWN_MASK,ALT=InputEvent.ALT_DOWN_MASK,SHIFT=InputEvent.SHIFT_DOWN_MASK;
    private static int checks;
    private static String ran="";
    public static void main(String[] a) throws Exception {
        UIManager.setLookAndFeel(new MetalLookAndFeel());
        check(!press(count(new JTextField("x")),KeyEvent.VK_V,CMD),"before: Cmd+V does nothing");
        MacKeys.install();
        for(JTextComponent t:new JTextComponent[]{new JTextField(),new JPasswordField(),new JFormattedTextField(),new JTextArea(),new JTextPane(),new JEditorPane()}){
            String n=t.getClass().getSimpleName();
            count(t);
            for(int m:new int[]{CMD,CTRL}){
                String k=n+(m==CMD?" Cmd+":" Ctrl+");
                ran="";press(t,KeyEvent.VK_V,m);check(ran.equals("paste-from-clipboard"),k+"V: "+ran);
                ran="";press(t,KeyEvent.VK_C,m);check(ran.equals("copy-to-clipboard"),k+"C: "+ran);
                ran="";press(t,KeyEvent.VK_X,m);check(ran.equals("cut-to-clipboard"),k+"X: "+ran);
                t.setText("one two");t.select(0,0);
                press(t,KeyEvent.VK_A,m);check("one two".equals(t.getSelectedText()),k+"A");
            }
        }
        for(JTextComponent t:new JTextComponent[]{new JTextField("one two"),new JTextArea("one two")}){
            t.setSize(400,40);t.setCaretPosition(7);
            press(t,KeyEvent.VK_LEFT,ALT);check(t.getCaretPosition()==4,"Option+Left: "+t.getCaretPosition());
            press(t,KeyEvent.VK_DOWN,CMD);check(t.getCaretPosition()==7,"Cmd+Down");
            press(t,KeyEvent.VK_UP,CMD|SHIFT);check("one two".equals(t.getSelectedText()),"Shift+Cmd+Up");
            t.setCaretPosition(7);
            press(t,KeyEvent.VK_BACK_SPACE,ALT);check(t.getText().equals("one "),"Option+Backspace: "+t.getText());
        }
        JTable table=new JTable(3,1);
        press(table,KeyEvent.VK_A,CMD,JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT);check(table.getSelectedRowCount()==3,"table Cmd+A");
        JList<String> list=new JList<>(new String[]{"a","b"});
        press(list,KeyEvent.VK_A,CMD);check(list.getSelectedIndices().length==2,"list Cmd+A");
        System.out.println("MAC_KEYS_OK checks="+checks);
    }
    private static JTextComponent count(JTextComponent t){
        for(String name:new String[]{"paste-from-clipboard","copy-to-clipboard","cut-to-clipboard"})
            t.getActionMap().put(name,new AbstractAction(){@Override public void actionPerformed(ActionEvent e){ran+=name;}});
        return t;
    }
    private static boolean press(JComponent c,int key,int modifiers){return press(c,key,modifiers,JComponent.WHEN_FOCUSED);}
    private static boolean press(JComponent c,int key,int modifiers,int condition){
        KeyStroke k=KeyStroke.getKeyStroke(key,modifiers);
        Object name=c.getInputMap(condition).get(k);
        Action action=name==null?null:c.getActionMap().get(name);
        return action!=null&&SwingUtilities.notifyAction(action,k,new KeyEvent(c,KeyEvent.KEY_PRESSED,0,modifiers,key,KeyEvent.CHAR_UNDEFINED),c,modifiers);
    }
    private static void check(boolean ok,String what){checks++;if(!ok)throw new AssertionError(what);}
}

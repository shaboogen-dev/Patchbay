package patchbay.loader;

import javax.swing.*;
import javax.swing.border.*;
import java.awt.*;
import java.awt.event.*;

import static patchbay.loader.PatchbayStyle.*;

/**
 * A question or a message that must be read, over the window in its own style: a header with the
 * title and ×, the text (a blank line starts a new paragraph), an optional muted note set apart below it,
 * and the buttons at the right, with room around each. Every dialog uses the same spacing. With two buttons the
 * first is the action and the second the safe answer: Enter, Esc, × and closing the dialog all give
 * the safe answer, so they never delete anything. With one button (a message) it is the only answer.
 */
final class PromptDialog extends JDialog {
    private static final int WIDTH=520;
    /** The spacing every dialog shares: the side margins, the gap between paragraphs, before the note and before the buttons. */
    private static final int SIDE=24,PARAGRAPH=10,NOTE_GAP=18,BUTTON_GAP=24;
    private boolean accepted;
    private final JPanel body;
    private final FlatButton accept,decline;

    PromptDialog(Window owner,String title,String detail,String note,String yes,String no,boolean dangerous){
        super(owner,title,Dialog.ModalityType.APPLICATION_MODAL);
        setUndecorated(true);setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        accept=new FlatButton(yes,dangerous?Kind.DANGER:Kind.NORMAL);
        decline=no==null?accept:new FlatButton(no);
        accept.addActionListener(e->{accepted=true;dispose();});
        if(decline!=accept)decline.addActionListener(e->dispose());

        JPanel head=new JPanel(new BorderLayout());head.setBackground(FRAME);
        head.setBorder(new CompoundBorder(new MatteBorder(0,0,1,0,LINE),new EmptyBorder(0,SIDE,0,8)));
        head.setPreferredSize(new Dimension(WIDTH,44));
        head.add(label(title,semibold(17),TEXT),BorderLayout.CENTER);
        JButton close=new JButton("×"){
            @Override protected void paintComponent(Graphics gr){
                Graphics2D g=(Graphics2D)gr.create();g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(getModel().isRollover()?TEXT:MUTED);g.setStroke(new BasicStroke(1.4f));
                int cx=getWidth()/2,cy=getHeight()/2;g.drawLine(cx-5,cy-5,cx+5,cy+5);g.drawLine(cx-5,cy+5,cx+5,cy-5);g.dispose();
            }
        };
        close.setContentAreaFilled(false);close.setBorderPainted(false);close.setFocusable(false);close.setRolloverEnabled(true);
        close.setPreferredSize(new Dimension(36,36));close.addActionListener(e->dispose());
        close.getAccessibleContext().setAccessibleName("Close");
        head.add(close,BorderLayout.EAST);

        body=new JPanel();body.setBackground(FRAME);body.setLayout(new BoxLayout(body,BoxLayout.Y_AXIS));
        body.setBorder(new EmptyBorder(20,SIDE,0,SIDE));
        boolean first=true;
        for(String para:detail.split("\n\s*\n")){
            if(!first)body.add(Box.createVerticalStrut(PARAGRAPH));
            JTextArea text=wrapping(para.strip(),ui(14),TEXT);text.setSize(new Dimension(WIDTH-2*SIDE,Short.MAX_VALUE));
            text.setAlignmentX(0);body.add(text);first=false;
        }
        if(note!=null){
            body.add(Box.createVerticalStrut(NOTE_GAP));
            JTextArea n=wrapping(note,ui(13),MUTED);n.setSize(new Dimension(WIDTH-2*SIDE,Short.MAX_VALUE));n.setAlignmentX(0);body.add(n);
        }
        JPanel buttons=decline==accept?row(null,accept):row(null,decline,accept);
        buttons.setBorder(new EmptyBorder(BUTTON_GAP,SIDE,20,SIDE));

        JPanel root=new JPanel(new BorderLayout());root.setBackground(FRAME);root.setBorder(new LineBorder(SHADOW));
        root.add(head,BorderLayout.NORTH);root.add(body,BorderLayout.CENTER);root.add(buttons,BorderLayout.SOUTH);
        setContentPane(root);
        getRootPane().setDefaultButton(decline);
        getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE,0),"decline");
        getRootPane().getActionMap().put("decline",new AbstractAction(){@Override public void actionPerformed(ActionEvent e){dispose();}});
        pack();
        setSize(WIDTH,getPreferredSize().height);
        addWindowListener(new WindowAdapter(){@Override public void windowOpened(WindowEvent e){decline.requestFocusInWindow();}});
    }
    /** Adds a link below the text (such as "Release notes"). Clicking it closes this dialog (as Cancel does), then runs
     *  {@code open}: one dialog at a time, so a link confirmation never opens on top of this one. */
    void link(String text,Runnable open){
        JLabel l=label(text,semibold(13),ACCENT);
        l.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));l.setAlignmentX(0);
        l.addMouseListener(new MouseAdapter(){
            @Override public void mouseClicked(MouseEvent e){dispose();SwingUtilities.invokeLater(open);}
            @Override public void mouseEntered(MouseEvent e){l.setForeground(TEXT);}
            @Override public void mouseExited(MouseEvent e){l.setForeground(ACCENT);}
        });
        body.add(Box.createVerticalStrut(10));body.add(l);
        pack();setSize(WIDTH,getPreferredSize().height);
    }
    /** Adds a control below the text (a field, a menu); Enter then gives the action, which a field needs. */
    private void extra(JComponent c){
        body.add(Box.createVerticalStrut(12));
        c.setAlignmentX(0);c.setMaximumSize(new Dimension(Integer.MAX_VALUE,CONTROL_HEIGHT));body.add(c);
        getRootPane().setDefaultButton(accept);
        pack();setSize(WIDTH,getPreferredSize().height);
        for(java.awt.event.WindowListener l:getWindowListeners())if(l instanceof WindowAdapter)removeWindowListener(l);
        addWindowListener(new WindowAdapter(){@Override public void windowOpened(WindowEvent e){c.requestFocusInWindow();}});
    }
    /** Asks for a line of text; null when cancelled. */
    static String input(Window owner,String title,String detail,String initial,String action){
        PromptDialog d=new PromptDialog(owner,title,detail,null,action,"Cancel",false);
        JTextField field=field(null);field.setText(initial==null?"":initial);
        d.extra(field);
        return d.ask()?field.getText():null;
    }
    /** Asks to choose one of {@code options} (the first is chosen at first); null when cancelled. */
    static <T> T choose(Window owner,String title,String detail,String note,java.util.List<T> options,String action){
        PromptDialog d=new PromptDialog(owner,title,detail,note,action,"Cancel",false);
        @SuppressWarnings("unchecked") T[] items=(T[])options.toArray();
        JComboBox<T> box=combo(items);
        d.extra(box);
        if(!d.ask())return null;
        @SuppressWarnings("unchecked") T chosen=(T)box.getSelectedItem();
        return chosen;
    }
    /**
     * Asks which font file each of Bitwig's font families uses ({@code guess} chosen at first; "Bitwig's own" keeps
     * Bitwig's font) and the font set's name ({@code name[0]}, changed in place). {@code describe} gives a file's
     * label (its name, and what it lacks). Null when cancelled.
     */
    static java.util.Map<String,String> fontFamilies(Window owner,String title,String detail,String note,String[] name,
            java.util.List<String> families,java.util.List<String> files,java.util.Map<String,String> guess,java.util.function.Function<String,String> describe){
        PromptDialog d=new PromptDialog(owner,title,detail,note,"Install","Cancel",false);
        JPanel grid=new JPanel(new GridBagLayout());grid.setOpaque(false);
        GridBagConstraints c=new GridBagConstraints();c.insets=new Insets(3,0,3,10);c.anchor=GridBagConstraints.WEST;
        JTextField field=field(null);field.setText(name[0]);
        c.gridx=0;c.gridy=0;grid.add(label("Name",ui(13),MUTED),c);
        c.gridx=1;c.weightx=1;c.fill=GridBagConstraints.HORIZONTAL;c.insets=new Insets(3,0,3,0);grid.add(field,c);
        String[] shown=new String[files.size()+1];shown[0]="Bitwig's own";
        for(int i=0;i<files.size();i++)shown[i+1]=describe.apply(files.get(i));
        java.util.Map<String,JComboBox<String>> boxes=new java.util.LinkedHashMap<>();
        int y=1;
        for(String fam:families){
            JComboBox<String> box=combo(shown);
            String g=guess.get(fam);int at=g==null?-1:files.indexOf(g);
            box.setSelectedIndex(at<0?0:at+1);
            c.gridx=0;c.gridy=y;c.weightx=0;c.fill=GridBagConstraints.NONE;c.insets=new Insets(3,0,3,10);grid.add(label(fam,ui(13),MUTED),c);
            c.gridx=1;c.weightx=1;c.fill=GridBagConstraints.HORIZONTAL;c.insets=new Insets(3,0,3,0);grid.add(box,c);
            boxes.put(fam,box);y++;
        }
        d.body.add(Box.createVerticalStrut(12));grid.setAlignmentX(0);d.body.add(grid);
        d.getRootPane().setDefaultButton(d.accept);
        d.pack();d.setSize(WIDTH+60,d.getPreferredSize().height);
        if(!d.ask())return null;
        name[0]=field.getText().strip();
        java.util.Map<String,String> out=new java.util.LinkedHashMap<>();
        for(var e:boxes.entrySet()){int i=e.getValue().getSelectedIndex();out.put(e.getKey(),i<=0?null:files.get(i-1));}
        return out;
    }
    /** Shows it centred over its window; true if the first button was chosen. */
    boolean ask(){setLocationRelativeTo(getOwner());setVisible(true);return accepted;}
    /** Asks before an action; true only if the action's button was pressed. */
    static boolean confirm(Window owner,String title,String detail,String note,String action){
        return new PromptDialog(owner,title,detail,note,action,"Cancel",action.startsWith("Delete")||action.startsWith("Clear")).ask();
    }
    /** A message with a single OK. */
    static void inform(Window owner,String title,String detail){
        new PromptDialog(owner,title,detail,null,"OK",null,false).ask();
    }
}

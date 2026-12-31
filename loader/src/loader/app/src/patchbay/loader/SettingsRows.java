package patchbay.loader;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.RoundRectangle2D;
import java.util.List;
import java.util.Locale;
import static patchbay.loader.PatchbayStyle.*;

/**
 * The Settings page's parts: one centred column of groups. A group is a small capitals heading (with at most
 * one control at its right) above a rounded box of rows split by 1 px rules. A row is a title with one grey
 * line under it at the left and its control at the right; everything applies at once.
 */
final class SettingsRows {
    private SettingsRows(){}
    /** The column's widest, and a row's least height. */
    static final int COLUMN=760,ROW_HEIGHT=60,SIDE=18;

    /** The centred column of the page: at most {@link #COLUMN} wide, with the page's margins. */
    static JPanel column(List<JComponent> parts){
        JPanel col=new JPanel();col.setOpaque(false);col.setLayout(new BoxLayout(col,BoxLayout.Y_AXIS));
        for(JComponent p:parts){p.setAlignmentX(0);col.add(p);}
        col.add(Box.createVerticalStrut(28));
        JPanel outer=new JPanel(null){
            @Override public void doLayout(){int w=Math.min(COLUMN,Math.max(200,getWidth()-48));col.setBounds((getWidth()-w)/2,0,w,col.getPreferredSize().height);}
            @Override public Dimension getPreferredSize(){
                int w=getParent()==null?COLUMN:Math.min(COLUMN,Math.max(200,getParent().getWidth()-48));
                col.setSize(w,col.getHeight());col.doLayout();
                return new Dimension(COLUMN+48,col.getPreferredSize().height);
            }
        };
        outer.setOpaque(false);outer.add(col);
        return outer;
    }
    /** A group's heading: small capitals, as the sidebar's LIBRARY and SYSTEM; {@code right} at its right, or null. */
    static JComponent heading(String title,JComponent right){
        JPanel p=new JPanel(new BorderLayout()){@Override public Dimension getMaximumSize(){return new Dimension(Integer.MAX_VALUE,getPreferredSize().height);}};
        p.setOpaque(false);
        JLabel l=label(title.toUpperCase(Locale.ROOT),caps(11),readable(DIM,WELL,ICON_MIN));l.setBorder(new EmptyBorder(0,4,0,0));
        p.add(l,BorderLayout.WEST);
        if(right!=null)p.add(right,BorderLayout.EAST);
        p.setBorder(new EmptyBorder(22,0,8,0));
        p.setAlignmentX(0);
        return p;
    }
    /** The rounded box (the panel colour, as the status page's disc) holding rows, a 1 px rule between each two. */
    static JPanel box(JComponent... rows){
        JPanel g=new JPanel(){
            @Override protected void paintComponent(Graphics gr){
                Graphics2D g2=(Graphics2D)gr.create();g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(FRAME);g2.fill(new RoundRectangle2D.Double(0,0,getWidth(),getHeight(),CORNER,CORNER));
                g2.setColor(readable(HAIR,FRAME,1.25));
                for(int i=0;i<getComponentCount();i++){Component c=getComponent(i);if(c instanceof Rule)g2.fillRect(SIDE,c.getY(),getWidth()-SIDE,1);}
                g2.dispose();
            }
            @Override public Dimension getMaximumSize(){return new Dimension(Integer.MAX_VALUE,getPreferredSize().height);}
        };
        g.setOpaque(false);g.putClientProperty(PAINTED_BACKGROUND,(java.util.function.Supplier<Color>)()->FRAME);
        g.setLayout(new BoxLayout(g,BoxLayout.Y_AXIS));
        fill(g,rows);
        g.setAlignmentX(0);
        return g;
    }
    /** Puts {@code rows} into a box (made by {@link #box}) in place of what it held. */
    static void fill(JPanel box,JComponent... rows){
        box.removeAll();
        for(int i=0;i<rows.length;i++){rows[i].setAlignmentX(0);box.add(rows[i]);if(i<rows.length-1)box.add(new Rule());}
        box.revalidate();box.repaint();
    }
    /** Where a rule is drawn between two rows. */
    private static final class Rule extends JComponent {
        Rule(){setPreferredSize(new Dimension(1,1));setMaximumSize(new Dimension(Integer.MAX_VALUE,1));}
    }
    /** A small note under a box, dim. */
    static JComponent note(String text){
        JLabel l=shrinkingLabel(text,ui(12),readable(DIM,WELL,ICON_MIN));l.setBorder(new EmptyBorder(8,4,0,4));l.setAlignmentX(0);
        return l;
    }

    /** A row: the title and one grey line (or none) at the left, the controls at the right. */
    static final class Row extends JPanel {
        final JLabel title,line;
        Row(String title,String line,Component... controls){
            super(new BorderLayout(16,0));setOpaque(false);
            JPanel text=new JPanel();text.setOpaque(false);text.setLayout(new BoxLayout(text,BoxLayout.Y_AXIS));
            this.title=new Text(title,ui(14),TEXT);this.title.setAlignmentX(0);text.add(this.title);
            this.line=line==null?null:new Text(line,ui(13),MUTED);
            if(this.line!=null){text.add(Box.createVerticalStrut(3));this.line.setAlignmentX(0);text.add(this.line);}
            JPanel left=new JPanel(new GridBagLayout());left.setOpaque(false);
            left.add(text,new GridBagConstraints(0,0,1,1,1,1,GridBagConstraints.WEST,GridBagConstraints.HORIZONTAL,new Insets(0,0,0,0),0,0));
            add(left,BorderLayout.CENTER);
            if(controls.length>0){
                JPanel right=new JPanel(new FlowLayout(FlowLayout.RIGHT,8,0));right.setOpaque(false);
                for(Component c:controls)right.add(c);
                JPanel wrap=new JPanel(new GridBagLayout());wrap.setOpaque(false);wrap.add(right);
                add(wrap,BorderLayout.EAST);
            }
            setBorder(new EmptyBorder(10,SIDE,10,SIDE-8));
        }
        /** The title in another colour (red for a status that needs action). */
        Row titleColour(Color c){title.setForeground(c);return this;}
        /** The grey line in another colour (red for a problem). */
        Row lineColour(Color c){if(line!=null)line.setForeground(c);return this;}
        /** Dimmed: the title at the disabled-text minimum, the controls off; the line says why. */
        Row dimmed(){title.setForeground(DIM);((Text)title).min=ICON_MIN;setControlsEnabled(this,false);return this;}
        /** The same tooltip over the whole row's text. */
        Row tip(String tip){title.setToolTipText(tip);if(line!=null)line.setToolTipText(tip);return this;}
        private static void setControlsEnabled(Container c,boolean on){for(Component k:c.getComponents()){if(!(k instanceof JLabel))k.setEnabled(on);if(k instanceof Container cc)setControlsEnabled(cc,on);}}
        @Override public Dimension getPreferredSize(){Dimension d=super.getPreferredSize();return new Dimension(d.width,Math.max(ROW_HEIGHT,d.height));}
        @Override public Dimension getMaximumSize(){return new Dimension(Integer.MAX_VALUE,getPreferredSize().height);}
    }

    /** Row text: cut with "…" when narrow, its colour kept readable against what is behind it while it paints
     *  ({@code min}: 4.5:1, or 3:1 for a dimmed title). */
    static final class Text extends JLabel {
        double min=TEXT_MIN;private boolean painting;
        Text(String s,Font f,Color c){super(s);setFont(f);setForeground(c);}
        @Override public Dimension getMinimumSize(){return new Dimension(0,super.getPreferredSize().height);}
        @Override protected void paintComponent(Graphics g){painting=true;try{super.paintComponent(g);}finally{painting=false;}}
        @Override public Color getForeground(){Color c=super.getForeground();return painting?readable(c,backdrop(this),min):c;}
    }
    /**
     * A button drawn as accent text ("+ Add Source…", "Open ↗"): underlined while hovered, with the ring of
     * keyboard mode, its colour kept readable against what is behind it.
     */
    static final class TextButton extends JButton {
        TextButton(String text){
            super(text);
            setContentAreaFilled(false);setBorderPainted(false);setFocusPainted(false);setOpaque(false);setRolloverEnabled(true);
            setFont(ui(14));setBorder(new EmptyBorder(4,6,4,6));setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setHorizontalAlignment(LEFT);
        }
        @Override protected void paintComponent(Graphics gr){
            Graphics2D g=(Graphics2D)gr.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            Color ink=readable(isEnabled()?ACCENT:DIM,backdrop(this),isEnabled()?TEXT_MIN:ICON_MIN);
            g.setFont(getFont());g.setColor(ink);
            FontMetrics fm=g.getFontMetrics();Insets in=getInsets();
            int x=in.left,y=(getHeight()-fm.getHeight())/2+fm.getAscent();
            g.drawString(getText(),x,y);
            if(isEnabled()&&getModel().isRollover())g.fillRect(x,y+2,fm.stringWidth(getText()),1);
            if(showsFocus(this)){g.setColor(ACCENT);g.draw(new RoundRectangle2D.Float(0.5f,0.5f,getWidth()-1,getHeight()-1,CORNER,CORNER));}
            g.dispose();
        }
    }

    /** What has the keyboard inside {@code root}, as a key {@link #refocus} finds again in a page built anew; null if nothing there has it. */
    static String focusKey(Container root){
        Component o=KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
        if(o==null||!SwingUtilities.isDescendingFrom(o,root))return pending;
        return key(o);
    }
    /** A refocus not yet done: a second refill in the same event (rows, then the whole page) keeps it. */
    private static String pending;
    private static String key(Component c){
        javax.accessibility.AccessibleContext ac=c.getAccessibleContext();
        String name=ac==null?null:ac.getAccessibleName();
        return c.getClass().getName()+"|"+(name==null?"":name)+"|"+(c instanceof AbstractButton b?b.getText():"");
    }
    /** Gives the keyboard back to the component in {@code root} with {@code key} (refilling a page keeps the keyboard where it was). */
    static void refocus(Container root,String key){
        if(key==null)return;
        Component found=find(root,key);
        if(found==null)return;
        boolean first=pending==null;
        pending=key;
        found.requestFocusInWindow();
        // Removing the old one may move the keyboard on afterwards: put it back once that has run.
        if(first)SwingUtilities.invokeLater(()->{
            String k=pending;pending=null;
            Component now=find(root,k);
            if(now!=null&&now.isShowing()&&!now.isFocusOwner())now.requestFocusInWindow();
        });
    }
    private static Component find(Container c,String key){
        for(Component k:c.getComponents()){
            if(k.isFocusable()&&k.isEnabled()&&key.equals(key(k)))return k;
            if(k instanceof Container cc){Component f=find(cc,key);if(f!=null)return f;}
        }
        return null;
    }
    /** Shift+F10 and the context-menu key on {@code c} show {@code menu} (as a right-click does on {@code row}). */
    static void menu(JComponent row,JComponent c,java.util.function.Supplier<JPopupMenu> menu){
        MouseAdapter m=new MouseAdapter(){
            @Override public void mousePressed(MouseEvent e){maybe(e);}
            @Override public void mouseReleased(MouseEvent e){maybe(e);}
            private void maybe(MouseEvent e){if(e.isPopupTrigger()){Point p=SwingUtilities.convertPoint(e.getComponent(),e.getPoint(),row);menu.get().show(row,p.x,p.y);}}
        };
        addAll(row,m);
        InputMap in=c.getInputMap(JComponent.WHEN_FOCUSED);
        in.put(KeyStroke.getKeyStroke(KeyEvent.VK_F10,InputEvent.SHIFT_DOWN_MASK),"row-menu");
        in.put(KeyStroke.getKeyStroke(KeyEvent.VK_CONTEXT_MENU,0),"row-menu");
        // From the keyboard: under the control, its right edge on the control's (the controls sit at the right of the page).
        c.getActionMap().put("row-menu",new AbstractAction(){@Override public void actionPerformed(ActionEvent e){
            JPopupMenu m=menu.get();m.show(c,c.getWidth()-m.getPreferredSize().width,c.getHeight());
        }});
    }
    private static void addAll(Component c,MouseListener m){c.addMouseListener(m);if(c instanceof Container k)for(Component x:k.getComponents())addAll(x,m);}
}

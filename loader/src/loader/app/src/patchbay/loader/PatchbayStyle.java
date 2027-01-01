package patchbay.loader;

import javax.swing.*;
import javax.swing.border.*;
import javax.swing.plaf.basic.BasicComboBoxUI;
import javax.swing.plaf.basic.BasicScrollBarUI;
import javax.swing.plaf.metal.MetalLookAndFeel;
import java.awt.*;
import java.awt.font.TextAttribute;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.*;
import java.util.List;

/**
 * Patchbay's look, in one place: the colours of the brand mock-up, the bundled fonts (Outfit for
 * the interface, JetBrains Mono for logs; the platform's own when the build carries none), the
 * socket-and-cable mark, and the few controls every page shares. Everything is flat: fills and
 * one-pixel lines, no gradients, no shadows, no motion.
 */
final class PatchbayStyle {
    private PatchbayStyle(){}

    // The palette. These are the brand look's colours until a look is chosen ({@link #applyPalette}): a skin
    // file or Match my Bitwig theme (Skins) replaces them, and the window is recoloured in place. Code reads
    // them where it paints or builds, so nothing may keep a copy of its own.
    static Color TITLE=new Color(0x17181A),FRAME=new Color(0x26282B),HEAD=new Color(0x313337);
    static Color WELL=new Color(0x1C1D20),BLACK=new Color(0x121315),LINE=new Color(0x3B3D42),HAIR=new Color(0x25262A);
    static Color TEXT=new Color(0xE4E5E7),MUTED=new Color(0x9C9FA5),DIM=new Color(0x63666C);
    static Color FAULT=new Color(0xF0524A),FAULT_BG=new Color(0x2E1A19),FAULT_INK=new Color(0x1F0F0E);
    /** Warnings: what needs attention but doesn't block Load (fault is for what does). */
    static Color CAUTION=new Color(0xE8B33C),CAUTION_BG=new Color(0x2E2717),CAUTION_INK=new Color(0x211904);
    /** Patch Teal: the accent, its text, and the selected-row tint. */
    static Color ACCENT=new Color(0x2EC4B6),ACCENT_INK=new Color(0x06201D),ACCENT_SEL=new Color(0x1E3836);
    static Color CONTROL=new Color(0x2E3034),CONTROL_HOVER=new Color(0x36383D),SHADOW=new Color(0x000000);
    /** The text of logs and code, on {@link #BLACK}. */
    static Color LOG_TEXT=new Color(0xC9CBCF);

    /**
     * The skin keys, in the order a skin file lists them, each with the brand look's colour. A key is what a
     * skin file writes before "=": lower case, words separated by single spaces.
     */
    static final Map<String,Color> DEFAULTS;
    static {
        Map<String,Color> d=new LinkedHashMap<>();
        d.put("background",WELL);d.put("panel",FRAME);d.put("header",HEAD);d.put("footer",TITLE);d.put("well",BLACK);
        d.put("line",LINE);d.put("hairline",HAIR);d.put("shadow",SHADOW);
        d.put("text",TEXT);d.put("muted",MUTED);d.put("dim",DIM);d.put("log text",LOG_TEXT);
        d.put("accent",ACCENT);d.put("accent text",ACCENT_INK);d.put("accent selected",ACCENT_SEL);
        d.put("control",CONTROL);d.put("control hover",CONTROL_HOVER);
        d.put("fault",FAULT);d.put("fault background",FAULT_BG);d.put("fault text",FAULT_INK);
        d.put("caution",CAUTION);d.put("caution background",CAUTION_BG);d.put("caution text",CAUTION_INK);
        DEFAULTS=Collections.unmodifiableMap(d);
    }
    /** The palette now in use, by key. */
    static Map<String,Color> palette(){
        Map<String,Color> p=new LinkedHashMap<>();
        p.put("background",WELL);p.put("panel",FRAME);p.put("header",HEAD);p.put("footer",TITLE);p.put("well",BLACK);
        p.put("line",LINE);p.put("hairline",HAIR);p.put("shadow",SHADOW);
        p.put("text",TEXT);p.put("muted",MUTED);p.put("dim",DIM);p.put("log text",LOG_TEXT);
        p.put("accent",ACCENT);p.put("accent text",ACCENT_INK);p.put("accent selected",ACCENT_SEL);
        p.put("control",CONTROL);p.put("control hover",CONTROL_HOVER);
        p.put("fault",FAULT);p.put("fault background",FAULT_BG);p.put("fault text",FAULT_INK);
        p.put("caution",CAUTION);p.put("caution background",CAUTION_BG);p.put("caution text",CAUTION_INK);
        return p;
    }
    /** Whether the palette is a light one (its background is light): the title bar follows it. */
    static boolean light(){return luminance(WELL)>0.4;}
    /** WCAG relative luminance, 0 (black) to 1 (white). */
    static double luminance(Color c){
        double[] v={c.getRed()/255.0,c.getGreen()/255.0,c.getBlue()/255.0};
        for(int i=0;i<3;i++)v[i]=v[i]<=0.03928?v[i]/12.92:Math.pow((v[i]+0.055)/1.055,2.4);
        return 0.2126*v[0]+0.7152*v[1]+0.0722*v[2];
    }
    /** WCAG contrast ratio of two colours, 1 to 21. */
    static double contrast(Color a,Color b){
        double x=luminance(a),y=luminance(b);
        return (Math.max(x,y)+0.05)/(Math.min(x,y)+0.05);
    }
    /** The least contrast text needs on what is behind it, and icons, disabled text and status dots. */
    static final double TEXT_MIN=4.5,ICON_MIN=3;
    /**
     * The readability guard, measured where a colour is drawn: {@code fg} when it reads on {@code bg} at
     * {@code min}; else {@code fg} moved towards black or white (whichever reads better on {@code bg}) just far
     * enough that it does. A look whose colours read is drawn as it is; one that doesn't (a skin, or a Bitwig theme
     * whose surfaces differ more than Patchbay's) keeps its hue where it can.
     */
    static Color readable(Color fg,Color bg,double min){
        if(fg==null||bg==null||contrast(fg,bg)>=min)return fg;
        Color to=contrast(Color.BLACK,bg)>=contrast(Color.WHITE,bg)?Color.BLACK:Color.WHITE;
        for(int i=1;i<=20;i++){Color c=Skins.mix(fg,to,i/20.0);if(contrast(c,bg)>=min)return c;}
        return to;
    }
    /** What is painted behind {@code c}: its own background when it is opaque, else the nearest opaque parent's. */
    /** Client property: what gives the colour a non-opaque component paints itself (a rounded box), for {@link #backdrop};
     *  a {@code Supplier<Color>}, read as it paints, so a look change is followed. */
    static final String PAINTED_BACKGROUND="patchbay.paintedBackground";
    static Color backdrop(Component c){
        for(Component a=c;a!=null;a=a.getParent()){
            if(a instanceof JComponent j&&j.getClientProperty(PAINTED_BACKGROUND) instanceof java.util.function.Supplier<?> painted&&painted.get() instanceof Color colour)return colour;
            if(a.isOpaque()&&a.getBackground()!=null)return a.getBackground();
        }
        return WELL;
    }
    /** A colour as #RRGGBB, for the README reader's style sheet. */
    static String hex(Color c){return String.format(Locale.ROOT,"#%02X%02X%02X",c.getRed(),c.getGreen(),c.getBlue());}

    /**
     * Makes {@code palette} (key to colour; a key left out takes the brand look's colour) the one in use, and
     * recolours every open window in place: each colour a component, border, table or text field was given
     * from the old palette becomes the same key's new colour. What paints from the palette repaints itself.
     * Swing's thread.
     */
    static void applyPalette(Map<String,Color> palette){
        applied=Map.copyOf(palette);
        Map<String,Color> full=new LinkedHashMap<>(DEFAULTS);
        palette.forEach((k,v)->{if(full.containsKey(k)&&v!=null)full.put(k,v);});
        // A look that leaves out the warning colours (one made before they existed) gets them mixed for its
        // own background, as its fault colours are, rather than the brand look's dark ones.
        if(!palette.isEmpty()){
            Color c=full.get("caution"),bg=full.get("background");
            if(!palette.containsKey("caution background"))full.put("caution background",Skins.mix(c,bg,0.85));
            if(!palette.containsKey("caution text"))full.put("caution text",contrast(Color.BLACK,c)>=contrast(Color.WHITE,c)?Skins.mix(c,Color.BLACK,0.88):Color.WHITE);
        }
        Map<String,Color> old=palette();
        // Each key gets its own Color object, even where two keys share a value, so an old colour is
        // found again by identity (by value only as a fallback).
        IdentityHashMap<Color,Color> byIdentity=new IdentityHashMap<>();
        Map<Integer,Color> byValue=new HashMap<>();
        Map<String,Color> fresh=new LinkedHashMap<>();
        for(var e:full.entrySet()){
            Color now=new Color(e.getValue().getRGB());
            fresh.put(e.getKey(),now);
            Color was=old.get(e.getKey());
            byIdentity.put(was,now);
            byValue.putIfAbsent(was.getRGB(),now);
            Color resource=UI_RESOURCES.get(was);
            if(resource!=null)byIdentity.put(resource,resource(now));
        }
        WELL=fresh.get("background");FRAME=fresh.get("panel");HEAD=fresh.get("header");TITLE=fresh.get("footer");BLACK=fresh.get("well");
        LINE=fresh.get("line");HAIR=fresh.get("hairline");SHADOW=fresh.get("shadow");
        TEXT=fresh.get("text");MUTED=fresh.get("muted");DIM=fresh.get("dim");LOG_TEXT=fresh.get("log text");
        ACCENT=fresh.get("accent");ACCENT_INK=fresh.get("accent text");ACCENT_SEL=fresh.get("accent selected");
        CONTROL=fresh.get("control");CONTROL_HOVER=fresh.get("control hover");
        FAULT=fresh.get("fault");FAULT_BG=fresh.get("fault background");FAULT_INK=fresh.get("fault text");
        CAUTION=fresh.get("caution");CAUTION_BG=fresh.get("caution background");CAUTION_INK=fresh.get("caution text");
        if(UIManager.getLookAndFeel() instanceof MetalLookAndFeel)installColours();
        java.util.function.UnaryOperator<Color> map=c->{
            if(c==null)return null;
            Color n=byIdentity.get(c);
            if(n==null)n=byValue.get(c.getRGB());
            return n==null?c:n;
        };
        for(Window w:Window.getWindows()){
            recolour(w,map);
            w.repaint();
        }
    }
    /** The palette last given to {@link #applyPalette}, as given (empty: the brand look). */
    private static Map<String,Color> applied=Map.of();
    static Map<String,Color> applied(){return applied;}
    /** The ColorUIResource made for each palette colour in UIManager, by that colour. */
    private static final IdentityHashMap<Color,Color> UI_RESOURCES=new IdentityHashMap<>();
    private static javax.swing.plaf.ColorUIResource resource(Color c){
        Color r=UI_RESOURCES.computeIfAbsent(c,javax.swing.plaf.ColorUIResource::new);
        return (javax.swing.plaf.ColorUIResource)r;
    }

    /** A component or icon holding a palette colour of its own: told the new colours when the look changes. */
    interface Tinted{void recolour(java.util.function.UnaryOperator<Color> map);}

    /** One component and everything under it: its colours, its border's, and its popups'. */
    private static void recolour(Component c,java.util.function.UnaryOperator<Color> map){
        if(c instanceof Tinted t)t.recolour(map);
        if(c instanceof JLabel l&&l.getIcon() instanceof Tinted t)t.recolour(map);
        if(c instanceof AbstractButton b&&b.getIcon() instanceof Tinted t)t.recolour(map);
        if(c.isBackgroundSet()){Color b=c.getBackground(),n=map.apply(b);if(n!=b)c.setBackground(n);}
        if(c.isForegroundSet()){Color f=c.getForeground(),n=map.apply(f);if(n!=f)c.setForeground(n);}
        if(c instanceof JComponent j){
            Border b=j.getBorder(),n=border(b,map);
            if(n!=b)j.setBorder(n);
            if(j.getComponentPopupMenu()!=null)recolour(j.getComponentPopupMenu(),map);
        }
        if(c instanceof javax.swing.text.JTextComponent t){
            t.setCaretColor(map.apply(t.getCaretColor()));t.setSelectionColor(map.apply(t.getSelectionColor()));
            t.setSelectedTextColor(map.apply(t.getSelectedTextColor()));t.setDisabledTextColor(map.apply(t.getDisabledTextColor()));
        }
        if(c instanceof JTable t){
            t.setGridColor(map.apply(t.getGridColor()));
            t.setSelectionBackground(map.apply(t.getSelectionBackground()));t.setSelectionForeground(map.apply(t.getSelectionForeground()));
            if(t.getTableHeader()!=null)recolour(t.getTableHeader(),map);
        }
        if(c instanceof JList<?> l){l.setSelectionBackground(map.apply(l.getSelectionBackground()));l.setSelectionForeground(map.apply(l.getSelectionForeground()));}
        if(c instanceof JMenu m)recolour(m.getPopupMenu(),map);
        if(c instanceof JComboBox<?> box&&box.getUI().getAccessibleChild(box,0) instanceof Component popup)recolour(popup,map);
        if(c instanceof Container k)for(Component child:k.getComponents())recolour(child,map);
    }
    /** The border with its colours mapped: the same object when nothing changes. */
    private static Border border(Border b,java.util.function.UnaryOperator<Color> map){
        if(b instanceof CompoundBorder cb){
            Border o=border(cb.getOutsideBorder(),map),i=border(cb.getInsideBorder(),map);
            return o==cb.getOutsideBorder()&&i==cb.getInsideBorder()?b:new CompoundBorder(o,i);
        }
        if(b instanceof MatteBorder mb&&mb.getTileIcon()==null){
            Color n=map.apply(mb.getMatteColor());
            if(n==mb.getMatteColor())return b;
            Insets in=mb.getBorderInsets();
            return new MatteBorder(in.top,in.left,in.bottom,in.right,n);
        }
        if(b instanceof LineBorder lb){
            Color n=map.apply(lb.getLineColor());
            return n==lb.getLineColor()?b:new LineBorder(n,lb.getThickness(),lb.getRoundedCorners());
        }
        return b;
    }

    // ---- fonts ----
    private static final Font UI_REGULAR,UI_SEMIBOLD,MONO;
    /** True when the bundled fonts were found in the jar. */
    static final boolean BUNDLED_FONTS;
    static {
        Font regular=load("Outfit-Regular.ttf"),semibold=load("Outfit-SemiBold.ttf"),mono=load("JetBrainsMono-Regular.ttf");
        BUNDLED_FONTS=regular!=null&&semibold!=null&&mono!=null;
        String family=family("Segoe UI","Helvetica Neue","Noto Sans","DejaVu Sans","Dialog");
        UI_REGULAR=regular!=null?regular:new Font(family,Font.PLAIN,14);
        String semiFamily=family("Segoe UI Semibold",family);
        UI_SEMIBOLD=semibold!=null?semibold:new Font(semiFamily,semiFamily.equals(family)?Font.BOLD:Font.PLAIN,14);
        MONO=mono!=null?mono:new Font(family("Consolas","Menlo","DejaVu Sans Mono","Monospaced"),Font.PLAIN,13);
    }
    private static Font load(String name){
        try(InputStream in=PatchbayStyle.class.getResourceAsStream("fonts/"+name)){
            if(in==null)return null;
            Font f=Font.createFont(Font.TRUETYPE_FONT,in);
            GraphicsEnvironment.getLocalGraphicsEnvironment().registerFont(f);
            return f;
        }catch(Exception unreadable){return null;}
    }
    private static String family(String... candidates){
        Set<String> installed=new HashSet<>();
        for(String n:GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames(Locale.ROOT))installed.add(n.toLowerCase(Locale.ROOT));
        for(String c:candidates)if(installed.contains(c.toLowerCase(Locale.ROOT)))return c;
        return Font.DIALOG;
    }
    static Font ui(float size){return UI_REGULAR.deriveFont(Font.PLAIN,size);}
    static Font semibold(float size){return UI_SEMIBOLD.deriveFont(size);}
    static Font mono(float size){return MONO.deriveFont(Font.PLAIN,size);}
    /** Small capitals for panel headers, column heads and sidebar groups: semibold, tracked +9%. */
    static Font caps(float size){
        Map<TextAttribute,Object> a=new HashMap<>();a.put(TextAttribute.TRACKING,0.09f);
        return semibold(size).deriveFont(a);
    }

    /** The look and feel under the painted controls: Metal, so every platform starts the same,
     *  with the defaults it would otherwise draw in light colours set dark. */
    static void install() throws Exception {
        UIManager.put("swing.boldMetal",Boolean.FALSE);
        UIManager.setLookAndFeel(new MetalLookAndFeel());
        if(BmlPaths.MAC)MacKeys.install();
        Font base=ui(14);
        for(String key:List.of("Label.font","Button.font","CheckBox.font","TextField.font","ComboBox.font","Table.font",
                "TableHeader.font","TextArea.font","TextPane.font","EditorPane.font","List.font","PopupMenu.font","MenuItem.font","OptionPane.font"))
            UIManager.put(key,new javax.swing.plaf.FontUIResource(base));
        installColours();
        installFocusMode();
        UIManager.put("ToolTip.enableToolTipMode","none");
        UIManager.put("ScrollPane.border",BorderFactory.createEmptyBorder());
        ToolTipManager.sharedInstance().setEnabled(false);
    }
    /** The look and feel's colours, from the palette in use. */
    private static void installColours(){
        for(String key:List.of("Panel.background","OptionPane.background","Viewport.background","ScrollPane.background",
                "SplitPane.background","PopupMenu.background","List.background","Table.background","TextArea.background"))
            UIManager.put(key,resource(WELL));
        for(String key:List.of("Label.foreground","List.foreground","Table.foreground","TextField.foreground","TextArea.foreground",
                "CheckBox.foreground","Button.foreground","ComboBox.foreground","OptionPane.messageForeground"))
            UIManager.put(key,resource(TEXT));
        UIManager.put("List.selectionBackground",resource(ACCENT_SEL));
        UIManager.put("List.selectionForeground",resource(TEXT));
        UIManager.put("ComboBox.selectionBackground",resource(ACCENT_SEL));
        UIManager.put("ComboBox.selectionForeground",resource(TEXT));
        UIManager.put("ComboBox.background",resource(CONTROL));
        UIManager.put("TextField.selectionBackground",resource(ACCENT_SEL));
        UIManager.put("TextField.selectionForeground",resource(TEXT));
        UIManager.put("TextPane.selectionBackground",resource(ACCENT_SEL));
        UIManager.put("EditorPane.selectionBackground",resource(ACCENT_SEL));
        UIManager.put("TextArea.selectionBackground",resource(ACCENT_SEL));
        UIManager.put("PopupMenu.border",BorderFactory.createLineBorder(LINE));
        // Swing's own focus rings and focus-cell borders are off (every look change runs this again): Patchbay's
        // painters draw focus themselves, and only in keyboard mode ({@link #showsFocus}).
        Color none=new Color(0,0,0,0);
        for(String key:List.of("Button.focus","CheckBox.focus","RadioButton.focus","ToggleButton.focus","TabbedPane.focus","Slider.focus"))
            UIManager.put(key,none);
        javax.swing.border.Border noCell=BorderFactory.createEmptyBorder(1,1,1,1);
        for(String key:List.of("List.focusCellHighlightBorder","List.focusSelectedCellHighlightBorder","Table.focusCellHighlightBorder","Table.focusSelectedCellHighlightBorder"))
            UIManager.put(key,noCell);
    }

    // ---- focus: shown only while the keyboard navigates ----
    /**
     * Keyboard mode, one switch for the whole app: on when a key that moves around is pressed (Tab, Shift+Tab,
     * the arrows, Home, End, Page Up and Down outside a text field, Shift+F10, the context-menu key), off at any
     * mouse press. Typing, and a text field's own arrows, leave it as it is. Every focus painter asks
     * {@link #showsFocus}, so a click never shows a focus ring and the keyboard always does.
     */
    private static volatile boolean keyboardMode;
    private static boolean focusModeInstalled;
    /** Whether {@code c} draws its focus ring now: it has the keyboard focus, and the keyboard is navigating. */
    static boolean showsFocus(Component c){return keyboardMode&&c!=null&&c.isFocusOwner();}
    static boolean keyboardMode(){return keyboardMode;}
    private static void installFocusMode(){
        if(focusModeInstalled)return;
        focusModeInstalled=true;
        Toolkit.getDefaultToolkit().addAWTEventListener(e->{
            if(e.getID()==java.awt.event.MouseEvent.MOUSE_PRESSED)setKeyboardMode(false);
            else if(e.getID()==java.awt.event.KeyEvent.KEY_PRESSED&&navigates((java.awt.event.KeyEvent)e))setKeyboardMode(true);
        },AWTEvent.KEY_EVENT_MASK|AWTEvent.MOUSE_EVENT_MASK);
        // Focus moving under keyboard mode repaints where it left and where it went.
        KeyboardFocusManager.getCurrentKeyboardFocusManager().addPropertyChangeListener("focusOwner",e->{
            if(!keyboardMode)return;
            repaintFocus(e.getOldValue() instanceof Component c?c:null);repaintFocus(e.getNewValue() instanceof Component c?c:null);
        });
    }
    private static boolean navigates(java.awt.event.KeyEvent k){
        int code=k.getKeyCode();
        if(code==java.awt.event.KeyEvent.VK_TAB||code==java.awt.event.KeyEvent.VK_CONTEXT_MENU)return true;
        if(code==java.awt.event.KeyEvent.VK_F10&&k.isShiftDown())return true;
        boolean moves=switch(code){
            case java.awt.event.KeyEvent.VK_UP,java.awt.event.KeyEvent.VK_DOWN,java.awt.event.KeyEvent.VK_LEFT,java.awt.event.KeyEvent.VK_RIGHT,
                 java.awt.event.KeyEvent.VK_HOME,java.awt.event.KeyEvent.VK_END,java.awt.event.KeyEvent.VK_PAGE_UP,java.awt.event.KeyEvent.VK_PAGE_DOWN->true;
            default->false;
        };
        // In a text field the arrows move the caret: that is typing, not moving around.
        return moves&&!(k.getComponent() instanceof javax.swing.text.JTextComponent);
    }
    private static void setKeyboardMode(boolean on){
        if(keyboardMode==on)return;
        keyboardMode=on;
        repaintFocus(KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner());
    }
    /** Repaints a component whose focus ring may have changed, with its table header (whose tick shows focus). */
    private static void repaintFocus(Component c){
        if(c==null)return;
        c.repaint();
        if(c instanceof JTable t&&t.getTableHeader()!=null)t.getTableHeader().repaint();
    }
    /** A one-pixel rule, in the accent while its component {@link #showsFocus shows focus}: fields and dropdowns. */
    static final class FocusRule extends AbstractBorder {
        @Override public void paintBorder(Component c,Graphics g,int x,int y,int w,int h){
            g.setColor(showsFocus(c)?ACCENT:LINE);g.drawRect(x,y,w-1,h-1);
        }
        @Override public Insets getBorderInsets(Component c,Insets in){in.set(1,1,1,1);return in;}
    }

    // ---- the mark ----
    /** The mark on a 16-unit grid: two sockets of a patchbay column joined by one looped cable. */
    static void paintMark(Graphics2D g,double x,double y,double size,Color rings,Color cable){
        Graphics2D m=(Graphics2D)g.create();
        m.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        m.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL,RenderingHints.VALUE_STROKE_PURE);
        m.translate(x,y);m.scale(size/16.0,size/16.0);
        m.setColor(cable);m.setStroke(new BasicStroke(2f,BasicStroke.CAP_BUTT,BasicStroke.JOIN_ROUND));
        m.draw(new CubicCurve2D.Double(5,4,15.5,4,15.5,12,5,12));
        m.setColor(rings);m.setStroke(new BasicStroke(1.5f));
        m.draw(new Ellipse2D.Double(5-2.75,4-2.75,5.5,5.5));
        m.draw(new Ellipse2D.Double(5-2.75,12-2.75,5.5,5.5));
        m.dispose();
    }
    static Icon markIcon(int size){
        return new Icon(){
            public int getIconWidth(){return size;}
            public int getIconHeight(){return size;}
            public void paintIcon(Component c,Graphics g,int x,int y){paintMark((Graphics2D)g,x,y,size,TEXT,ACCENT);}
        };
    }
    /** The window and taskbar icons: the mark on the title-bar grey, at 16, 20, 32, 48 and 256 px. */
    static List<Image> appIcons(){
        List<Image> out=new ArrayList<>();
        for(int size:new int[]{16,20,32,48,256}){
            BufferedImage img=new BufferedImage(size,size,BufferedImage.TYPE_INT_ARGB);
            Graphics2D g=img.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(TITLE);
            double r=Math.max(2,size*0.18);
            g.fill(new RoundRectangle2D.Double(0,0,size,size,r,r));
            paintMark(g,0,0,size,TEXT,ACCENT);
            g.dispose();
            out.add(img);
        }
        return out;
    }

    // ---- shared controls ----
    /** The one height of every button, dropdown and text field, so controls in a row line up. */
    static final int CONTROL_HEIGHT=28;
    /** The corner rounding of buttons and boxes (the Settings page's groups): one value for the whole window. */
    static final int CORNER=4;
    /** A flat button: {@link #CONTROL_HEIGHT} px, a one-pixel rule, square-ish corners.
     *  {@link Kind#PRIMARY} is the one filled control, the next thing to do (Load, or Stop / Quit
     *  while Bitwig runs); {@link Kind#DANGER} has red text (deleting). */
    enum Kind {NORMAL,PRIMARY,DANGER}
    static class FlatButton extends JButton {
        private Kind kind;
        private boolean swaps;
        FlatButton(String text){this(text,Kind.NORMAL);}
        FlatButton(String text,Kind kind){
            super(text);this.kind=kind;
            setContentAreaFilled(false);setBorderPainted(false);setFocusPainted(false);setOpaque(false);setRolloverEnabled(true);
            setFont(kind==Kind.PRIMARY?semibold(14):ui(13));
            setBorder(new EmptyBorder(0,12,0,12));
            setForeground(TEXT);
        }
        /** Makes this the filled primary button, or a plain one. A button that swaps keeps the width
         *  of its primary caption either way, so the row beside it never moves. */
        void setPrimary(boolean primary){
            swaps=true;
            Kind next=primary?Kind.PRIMARY:Kind.NORMAL;
            if(next==kind)return;
            kind=next;setFont(primary?semibold(14):ui(13));revalidate();repaint();
        }
        boolean isPrimary(){return kind==Kind.PRIMARY;}
        @Override public Dimension getPreferredSize(){
            Dimension d=super.getPreferredSize();
            int w=d.width;
            if(swaps){Insets in=getInsets();w=Math.max(w,getFontMetrics(semibold(14)).stringWidth(getText())+in.left+in.right);}
            return new Dimension(Math.max(w,40),CONTROL_HEIGHT);
        }
        @Override public Dimension getMaximumSize(){return getPreferredSize();}
        @Override protected void paintComponent(Graphics gr){
            Graphics2D g=(Graphics2D)gr.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            boolean on=isEnabled(),hover=on&&getModel().isRollover();
            Color fill,rule,ink;
            if(kind==Kind.PRIMARY&&on){fill=hover?ACCENT.brighter():ACCENT;rule=fill;ink=ACCENT_INK;}
            else{fill=hover?CONTROL_HOVER:CONTROL;rule=LINE;ink=!on?DIM:kind==Kind.DANGER?FAULT:TEXT;}
            ink=readable(ink,fill,on?TEXT_MIN:ICON_MIN);
            g.setColor(fill);g.fill(new RoundRectangle2D.Float(0,0,getWidth(),getHeight(),CORNER,CORNER));
            g.setColor(rule);g.draw(new RoundRectangle2D.Float(0.5f,0.5f,getWidth()-1,getHeight()-1,CORNER,CORNER));
            if(showsFocus(this)){g.setColor(ACCENT);g.draw(new RoundRectangle2D.Float(1.5f,1.5f,getWidth()-3,getHeight()-3,CORNER-1,CORNER-1));}
            paintLabel(g,ink);
            g.dispose();
        }
        /** The caption; Load overrides it to add its count. */
        void paintLabel(Graphics2D g,Color ink){
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setFont(getFont());g.setColor(ink);
            FontMetrics fm=g.getFontMetrics();
            g.drawString(getText(),(getWidth()-fm.stringWidth(getText()))/2,(getHeight()-fm.getHeight())/2+fm.getAscent());
        }
    }

    /** Load: the label at the left, the count of mods that will load at the right. */
    static final class LoadButton extends FlatButton {
        private int count;
        LoadButton(){super("Load",Kind.PRIMARY);}
        void setCount(int n){if(n!=count){count=n;repaint();}}
        @Override public Dimension getPreferredSize(){return new Dimension(Math.max(112,super.getPreferredSize().width+44),CONTROL_HEIGHT);}
        @Override void paintLabel(Graphics2D g,Color ink){
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setColor(ink);
            g.setFont(getFont());FontMetrics fm=g.getFontMetrics();
            int base=(getHeight()-fm.getHeight())/2+fm.getAscent();
            g.drawString(getText(),14,base);
            g.setFont(ui(13));String n=String.valueOf(count);
            g.drawString(n,getWidth()-14-g.getFontMetrics().stringWidth(n),base);
        }
    }

    /** A tick box: a 15 px square, accent-filled with a check when ticked, red with "!" when what
     *  it ticks blocks Load. The only control that ticks. */
    static final class Tick extends JCheckBox {
        private boolean fault;
        /** The focus ring reaches this far past the box: the box keeps that much room on its left. */
        static final int RING=3;
        Tick(String text){
            super(text);setOpaque(false);setFocusPainted(false);setFont(ui(13));setForeground(TEXT);setIconTextGap(8);
            setBorder(new EmptyBorder(2,1+RING,2,1));
            Icon icon=new Icon(){
                public int getIconWidth(){return 15;}
                public int getIconHeight(){return 15;}
                public void paintIcon(Component c,Graphics g,int x,int y){paintTick((Graphics2D)g,x,y,isSelected(),fault,isEnabled(),showsFocus(Tick.this));}
            };
            setIcon(icon);setSelectedIcon(icon);setDisabledIcon(icon);setDisabledSelectedIcon(icon);setRolloverIcon(icon);setPressedIcon(icon);
        }
        void setFault(boolean f){if(f!=fault){fault=f;repaint();}}
        /** Where the layout leaves margin on the left (a card's padding), the ring's room hangs into it,
         *  so the box lines up with the text beside it; at a container's edge the room stays inside. */
        @Override @SuppressWarnings("deprecation") public void reshape(int x,int y,int w,int h){super.reshape(x>=RING?x-RING:x,y,w,h);}
        @Override public void setEnabled(boolean b){super.setEnabled(b);setForeground(b?TEXT:DIM);}
        // The caption is guarded against what is behind it while it paints; the colour it keeps stays the palette's.
        private boolean painting;
        @Override protected void paintComponent(Graphics g){painting=true;try{super.paintComponent(g);}finally{painting=false;}}
        @Override public Color getForeground(){Color c=super.getForeground();return painting?readable(c,backdrop(this),isEnabled()?TEXT_MIN:ICON_MIN):c;}
    }
    static void paintTick(Graphics2D gr,int x,int y,boolean ticked,boolean fault,boolean enabled,boolean focused){
        Graphics2D g=(Graphics2D)gr.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        if(fault){
            g.setColor(FAULT);g.fill(new RoundRectangle2D.Float(x,y,15,15,3,3));
            g.setColor(FAULT_BG);g.setFont(semibold(11).deriveFont(Font.BOLD));
            FontMetrics fm=g.getFontMetrics();
            g.drawString("!",x+(15-fm.stringWidth("!"))/2f,y+(15-fm.getHeight())/2f+fm.getAscent());
        }else if(ticked){
            g.setColor(enabled?ACCENT:DIM);g.fill(new RoundRectangle2D.Float(x,y,15,15,3,3));
            g.setColor(enabled?ACCENT_INK:WELL);g.setStroke(new BasicStroke(2f,BasicStroke.CAP_BUTT,BasicStroke.JOIN_MITER));
            Path2D.Float check=new Path2D.Float();check.moveTo(x+3.5f,y+7.5f);check.lineTo(x+6.3f,y+10.3f);check.lineTo(x+11.6f,y+4.6f);
            g.draw(check);
        }else{
            g.setColor(enabled?DIM:HAIR.brighter());g.setStroke(new BasicStroke(1.5f));
            g.draw(new RoundRectangle2D.Float(x+0.75f,y+0.75f,13.5f,13.5f,3,3));
        }
        if(focused){g.setColor(ACCENT);g.setStroke(new BasicStroke(1f));g.draw(new RoundRectangle2D.Float(x-2.5f,y-2.5f,20,20,4,4));}
        g.dispose();
    }

    /** A tick box for "some of them": filled like a ticked box, with a dash instead of the tick. */
    static void paintMixedTick(Graphics2D gr,int x,int y,boolean enabled,boolean focused){
        Graphics2D g=(Graphics2D)gr.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(enabled?ACCENT:DIM);g.fill(new RoundRectangle2D.Float(x,y,15,15,3,3));
        g.setColor(enabled?ACCENT_INK:WELL);g.setStroke(new BasicStroke(2f,BasicStroke.CAP_BUTT,BasicStroke.JOIN_MITER));
        g.draw(new java.awt.geom.Line2D.Float(x+4f,y+7.5f,x+11f,y+7.5f));
        if(focused){g.setColor(ACCENT);g.setStroke(new BasicStroke(1f));g.draw(new RoundRectangle2D.Float(x-2.5f,y-2.5f,20,20,4,4));}
        g.dispose();
    }

    /** A dropdown: the control grey with a small arrow; its list on the frame grey. */
    /**
     * An on/off switch: a pill with a knob, accent when on. Space toggles it; its ring shows only in keyboard
     * mode, like every other control; its colours keep the readability minimums against what is behind it.
     * {@code name} is what a screen reader says.
     */
    static final class Switch extends JToggleButton {
        static final int W=38,H=22,RING=3;
        Switch(String name,boolean on){
            super();setSelected(on);
            setContentAreaFilled(false);setBorderPainted(false);setFocusPainted(false);setOpaque(false);setRolloverEnabled(true);
            setBorder(BorderFactory.createEmptyBorder());
            getAccessibleContext().setAccessibleName(name);setToolTipText(null);
        }
        @Override public Dimension getPreferredSize(){return new Dimension(W+2*RING,H+2*RING);}
        @Override public Dimension getMinimumSize(){return getPreferredSize();}
        @Override public Dimension getMaximumSize(){return getPreferredSize();}
        @Override protected void paintComponent(Graphics gr){
            Graphics2D g=(Graphics2D)gr.create();g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            Color behind=backdrop(this);
            boolean on=isSelected(),en=isEnabled(),hover=en&&getModel().isRollover();
            double x=RING,y=(getHeight()-H)/2.0;
            Color track=on?(en?ACCENT:Skins.mix(ACCENT,behind,0.55)):(hover?CONTROL_HOVER:CONTROL);
            g.setColor(track);g.fill(new RoundRectangle2D.Double(x,y,W,H,H,H));
            if(!on){g.setColor(readable(LINE,behind,en?ICON_MIN:1.5));g.draw(new RoundRectangle2D.Double(x+0.5,y+0.5,W-1,H-1,H-1,H-1));}
            double k=H-8,kx=on?x+W-4-k:x+4;
            g.setColor(readable(on?ACCENT_INK:MUTED,track,en?ICON_MIN:1.5));g.fill(new java.awt.geom.Ellipse2D.Double(kx,y+4,k,k));
            if(showsFocus(this)){g.setColor(ACCENT);g.setStroke(new BasicStroke(1f));g.draw(new RoundRectangle2D.Double(x-2.5,y-2.5,W+5,H+5,H+5,H+5));}
            g.dispose();
        }
    }
    static <T> JComboBox<T> combo(T[] items){
        JComboBox<T> box=new JComboBox<>(items);
        box.setUI(new BasicComboBoxUI(){
            @Override protected JButton createArrowButton(){
                JButton b=new JButton(){
                    @Override protected void paintComponent(Graphics gr){
                        Graphics2D g=(Graphics2D)gr.create();g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                        g.setColor(comboBox.isEnabled()?MUTED:DIM);int cx=getWidth()/2,cy=getHeight()/2;
                        g.fillPolygon(new int[]{cx-4,cx+4,cx},new int[]{cy-2,cy-2,cy+3},3);g.dispose();
                    }
                };
                b.setOpaque(false);b.setContentAreaFilled(false);b.setBorderPainted(false);b.setFocusable(false);
                b.setPreferredSize(new Dimension(22,22));
                return b;
            }
            @Override public void paintCurrentValueBackground(Graphics g,Rectangle bounds,boolean focus){}
            /** The shown value as the renderer draws it, also when disabled (Swing would swap in its own greys). */
            @SuppressWarnings("unchecked")
            @Override public void paintCurrentValue(Graphics g,Rectangle bounds,boolean focus){
                Component c=((ListCellRenderer<Object>)comboBox.getRenderer()).getListCellRendererComponent(listBox,comboBox.getSelectedItem(),-1,false,false);
                c.setFont(comboBox.getFont());
                currentValuePane.paintComponent(g,c,comboBox,bounds.x,bounds.y,bounds.width,bounds.height,false);
            }
            @Override public void paint(Graphics g,JComponent c){
                g.setColor(CONTROL);g.fillRect(0,0,c.getWidth(),c.getHeight());
                super.paint(g,c);
            }
            @Override protected javax.swing.plaf.basic.ComboPopup createPopup(){
                javax.swing.plaf.basic.BasicComboPopup p=new javax.swing.plaf.basic.BasicComboPopup(comboBox);
                p.setBorder(BorderFactory.createLineBorder(LINE));
                p.getList().setBackground(FRAME);p.getList().setForeground(TEXT);
                p.getList().setSelectionBackground(ACCENT_SEL);p.getList().setSelectionForeground(TEXT);
                return p;
            }
        });
        box.setFont(ui(13));box.setForeground(TEXT);box.setBackground(CONTROL);
        box.setBorder(new CompoundBorder(new FocusRule(),new EmptyBorder(0,4,0,0)));
        box.setRenderer(new DefaultListCellRenderer(){
            @Override public Component getListCellRendererComponent(JList<?> l,Object v,int i,boolean sel,boolean focus){
                super.getListCellRendererComponent(l,v,i,sel,false);
                setBorder(new EmptyBorder(4,6,4,8));setFont(ui(13));
                // Disabled, the shown value keeps 3:1 against the box (as disabled button captions do).
                setForeground(i<0&&!box.isEnabled()?readable(DIM,CONTROL,ICON_MIN):TEXT);setBackground(i<0?CONTROL:sel?ACCENT_SEL:FRAME);setOpaque(i>=0);
                return this;
            }
        });
        box.setPreferredSize(new Dimension(box.getPreferredSize().width,CONTROL_HEIGHT));
        box.setMaximumSize(box.getPreferredSize());
        return box;
    }

    /** A text field on the log black, with a muted hint while empty. */
    static JTextField field(String hint){
        JTextField f=new JTextField(){
            @Override protected void paintComponent(Graphics g){
                super.paintComponent(g);
                if(getText().isEmpty()&&hint!=null){
                    Graphics2D h=(Graphics2D)g.create();
                    h.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                    h.setColor(DIM);h.setFont(getFont());FontMetrics fm=h.getFontMetrics();
                    h.drawString(hint,getInsets().left,(getHeight()-fm.getHeight())/2+fm.getAscent());h.dispose();
                }
            }
        };
        f.setFont(ui(13));f.setBackground(BLACK);f.setForeground(TEXT);f.setCaretColor(TEXT);
        f.setSelectionColor(ACCENT_SEL);f.setSelectedTextColor(TEXT);
        f.setBorder(new CompoundBorder(new FocusRule(),new EmptyBorder(0,8,0,8)));
        f.setPreferredSize(new Dimension(250,CONTROL_HEIGHT));
        return f;
    }

    /** A thin dark scrollbar, drawn only when there is something to scroll. */
    static JScrollPane scroll(Component view,Color background){
        JScrollPane s=new JScrollPane(view);
        s.setBorder(BorderFactory.createEmptyBorder());s.setViewportBorder(null);
        s.getViewport().setBackground(background);s.setBackground(background);
        for(JScrollBar bar:new JScrollBar[]{s.getVerticalScrollBar(),s.getHorizontalScrollBar()}){
            bar.setUI(new BasicScrollBarUI(){
                @Override protected JButton createDecreaseButton(int o){return zero();}
                @Override protected JButton createIncreaseButton(int o){return zero();}
                private JButton zero(){JButton b=new JButton();b.setPreferredSize(new Dimension(0,0));b.setMinimumSize(new Dimension(0,0));b.setMaximumSize(new Dimension(0,0));return b;}
                @Override protected void paintTrack(Graphics g,JComponent c,Rectangle r){g.setColor(background);g.fillRect(r.x,r.y,r.width,r.height);}
                @Override protected void paintThumb(Graphics gr,JComponent c,Rectangle r){
                    if(r.isEmpty()||scrollbar.getVisibleAmount()>=scrollbar.getMaximum()-scrollbar.getMinimum())return;
                    Graphics2D g=(Graphics2D)gr.create();g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                    g.setColor(LINE);g.fillRoundRect(r.x+3,r.y+2,r.width-6,r.height-4,6,6);g.dispose();
                }
            });
            bar.setBackground(background);bar.setOpaque(true);
            if(bar.getOrientation()==Adjustable.VERTICAL)bar.setPreferredSize(new Dimension(11,0));else bar.setPreferredSize(new Dimension(0,11));
        }
        s.getVerticalScrollBar().setUnitIncrement(24);
        SmoothScroll.install(s);
        return s;
    }

    static JLabel label(String text,Font font,Color color){JLabel l=new JLabel(text);l.setFont(font);l.setForeground(color);return l;}

    /** A label that can shrink to no width (long text is cut with "…") but keeps its own height, so a
     *  BoxLayout row still centres it: a zero minimum height skews the row's vertical alignment. */
    static JLabel shrinkingLabel(String text,Font font,Color color){
        JLabel l=new JLabel(text){
            @Override public Dimension getMinimumSize(){return new Dimension(0,super.getPreferredSize().height);}
            // Guarded against what is behind it while it paints (the bottom bar, the error strip).
            private boolean painting;
            @Override protected void paintComponent(Graphics g){painting=true;try{super.paintComponent(g);}finally{painting=false;}}
            @Override public Color getForeground(){Color c=super.getForeground();return painting?readable(c,backdrop(this),TEXT_MIN):c;}
        };
        l.setFont(font);l.setForeground(color);return l;
    }

    /** Wrapping text that can't be edited, with no background of its own. */
    static JTextArea wrapping(String text,Font font,Color color){
        JTextArea a=new JTextArea(text){
            @Override public Dimension getPreferredSize(){
                // Wrap to the width it is given; with none yet, to a sensible line.
                if(getWidth()==0)setSize(new Dimension(560,Short.MAX_VALUE));
                return super.getPreferredSize();
            }
        };
        a.setEditable(false);a.setFocusable(false);a.setLineWrap(true);a.setWrapStyleWord(true);a.setOpaque(false);
        a.setFont(font);a.setForeground(color);a.setBorder(null);a.setHighlighter(null);
        return a;
    }

    /** A row of controls, left to right, 8 px apart; a null pushes what follows to the right end. */
    static JPanel row(Component... parts){
        JPanel p=new JPanel();p.setOpaque(false);p.setLayout(new BoxLayout(p,BoxLayout.X_AXIS));
        boolean first=true;
        for(Component c:parts){
            if(c==null){p.add(Box.createHorizontalGlue());first=true;continue;}
            if(!first)p.add(Box.createHorizontalStrut(8));
            if(c instanceof JComponent j){
                j.setAlignmentY(Component.CENTER_ALIGNMENT);
                // A control never shrinks below the shared height, so a row's controls stay one height.
                if(j.getPreferredSize().height==CONTROL_HEIGHT&&!j.isMinimumSizeSet())j.setMinimumSize(new Dimension(j.getMinimumSize().width,CONTROL_HEIGHT));
            }
            p.add(c);first=false;
        }
        return p;
    }

    /** A page's flat header strip: the title in small capitals, then a muted line. */
    static JPanel pageHeader(String title,JLabel meta){
        JPanel p=new JPanel(new FlowLayout(FlowLayout.LEFT,0,0)){
            @Override public Dimension getPreferredSize(){return new Dimension(super.getPreferredSize().width,30);}
        };
        p.setLayout(new BoxLayout(p,BoxLayout.X_AXIS));
        p.setBackground(HEAD);p.setBorder(new CompoundBorder(new MatteBorder(0,0,1,0,SHADOW),new EmptyBorder(0,14,0,14)));
        p.add(label(title.toUpperCase(Locale.ROOT),caps(12),TEXT));
        if(meta!=null){p.add(Box.createHorizontalStrut(14));meta.setFont(ui(12));meta.setForeground(MUTED);meta.setBorder(new EmptyBorder(0,0,0,3));p.add(meta);} // 3 px: the last letter isn't clipped
        p.add(Box.createHorizontalGlue());
        return p;
    }

    /** A right-click menu, drawn as a dropdown's list is: the frame grey in a hairline. */
    static JPopupMenu popupMenu(){
        JPopupMenu m=new JPopupMenu();
        m.setBackground(FRAME);m.setOpaque(true);
        m.setBorder(new CompoundBorder(new LineBorder(LINE),new EmptyBorder(3,0,3,0)));
        return m;
    }
    /** A menu entry: its text, tinted while highlighted. A greyed entry is dim and may say why
     *  after it (Patchbay has no tooltips). */
    static JMenuItem menuItem(String text,String reason,boolean enabled,Runnable action){
        JMenuItem item=new JMenuItem(text){
            @Override public Dimension getPreferredSize(){
                int w=getFontMetrics(ui(13)).stringWidth(text)+32;
                if(reason!=null)w+=getFontMetrics(ui(12)).stringWidth(reason)+14;
                return new Dimension(Math.max(170,w),28);
            }
            @Override protected void paintComponent(Graphics gr){
                Graphics2D g=(Graphics2D)gr.create();
                g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                g.setColor(isEnabled()&&getModel().isArmed()?ACCENT_SEL:FRAME);g.fillRect(0,0,getWidth(),getHeight());
                g.setFont(ui(13));FontMetrics fm=g.getFontMetrics();
                int base=(getHeight()-fm.getHeight())/2+fm.getAscent();
                g.setColor(isEnabled()?TEXT:DIM);g.drawString(text,16,base);
                if(reason!=null){g.setFont(ui(12));g.setColor(DIM);g.drawString(reason,16+fm.stringWidth(text)+14,base);}
                g.dispose();
            }
        };
        item.setOpaque(true);item.setBorder(new EmptyBorder(0,0,0,0));item.setEnabled(enabled);
        item.getAccessibleContext().setAccessibleDescription(reason);
        item.addActionListener(e->action.run());
        return item;
    }
    /** A submenu entry of a right-click menu, drawn as {@link #menuItem} is, with a small arrow; its
     *  menu is drawn as {@link #popupMenu} is. */
    static JMenu subMenu(String text,boolean enabled){
        JMenu m=new JMenu(text){
            @Override public Dimension getPreferredSize(){
                return new Dimension(Math.max(170,getFontMetrics(ui(13)).stringWidth(text)+32+18),28);
            }
            @Override protected void paintComponent(Graphics gr){
                Graphics2D g=(Graphics2D)gr.create();
                g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                boolean lit=isEnabled()&&(isSelected()||getModel().isArmed());
                g.setColor(lit?ACCENT_SEL:FRAME);g.fillRect(0,0,getWidth(),getHeight());
                g.setFont(ui(13));FontMetrics fm=g.getFontMetrics();
                g.setColor(isEnabled()?TEXT:DIM);g.drawString(text,16,(getHeight()-fm.getHeight())/2+fm.getAscent());
                // The arrow, as a dropdown's, pointing right.
                g.setColor(isEnabled()?MUTED:DIM);int cx=getWidth()-14,cy=getHeight()/2;
                g.fillPolygon(new int[]{cx-2,cx-2,cx+3},new int[]{cy-4,cy+4,cy},3);
                g.dispose();
            }
        };
        m.setOpaque(true);m.setBorder(new EmptyBorder(0,0,0,0));m.setEnabled(enabled);
        JPopupMenu p=m.getPopupMenu();
        p.setBackground(FRAME);p.setOpaque(true);
        p.setBorder(new CompoundBorder(new LineBorder(LINE),new EmptyBorder(3,0,3,0)));
        return m;
    }
    /** A choice in a submenu: drawn as {@link #menuItem} is, with Patchbay's tick box before it,
     *  ticked for the current choice. */
    static JMenuItem choiceItem(String text,boolean chosen,boolean enabled,Runnable action){
        JMenuItem item=new JMenuItem(text){
            @Override public Dimension getPreferredSize(){return new Dimension(Math.max(170,getFontMetrics(ui(13)).stringWidth(text)+CHOICE_TEXT+16),28);}
            @Override protected void paintComponent(Graphics gr){
                Graphics2D g=(Graphics2D)gr.create();
                g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                g.setColor(isEnabled()&&getModel().isArmed()?ACCENT_SEL:FRAME);g.fillRect(0,0,getWidth(),getHeight());
                paintTick(g,12,(getHeight()-15)/2,chosen,false,isEnabled(),false);
                g.setFont(ui(13));FontMetrics fm=g.getFontMetrics();
                g.setColor(isEnabled()?TEXT:DIM);g.drawString(text,CHOICE_TEXT,(getHeight()-fm.getHeight())/2+fm.getAscent());
                g.dispose();
            }
        };
        item.setOpaque(true);item.setBorder(new EmptyBorder(0,0,0,0));item.setEnabled(enabled);
        item.getAccessibleContext().setAccessibleDescription(chosen?"Chosen":null);
        if(action!=null)item.addActionListener(e->action.run());
        return item;
    }
    /** Where a choice's text starts: after the tick box. */
    private static final int CHOICE_TEXT=34;
    /** A hairline between groups of menu entries. */
    static JComponent menuRule(){
        JComponent rule=new JComponent(){
            @Override protected void paintComponent(Graphics g){g.setColor(LINE);g.fillRect(0,getHeight()/2,getWidth(),1);}
        };
        rule.setPreferredSize(new Dimension(10,9));
        return rule;
    }

    /** The strip of controls under a page header. */
    static JPanel controlStrip(JComponent content){
        JPanel p=new JPanel(new BorderLayout());p.setBackground(FRAME);
        p.setBorder(new CompoundBorder(new MatteBorder(0,0,1,0,SHADOW),new EmptyBorder(8,14,8,14)));
        p.add(content);return p;
    }
}

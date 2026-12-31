package patchbay.loader;

import javax.accessibility.AccessibleContext;
import javax.accessibility.AccessibleRole;
import javax.swing.*;
import java.awt.*;
import java.awt.geom.Ellipse2D;
import java.util.*;
import java.util.List;
import static patchbay.loader.PatchbayStyle.*;

/**
 * A page's status or empty state, using the whole page: the page's icon at 64 px on a disc in the panel colour
 * (a socket, with three fading rings around it), a headline, one short line, and, where the page has them, a row
 * of facts and the button that acts on the news. The block sits at the same place on every page: on the area between
 * the page's header and its bottom, whatever toolbar the page has. Painted flat, from the palette in use when it
 * paints; no motion.
 */
final class StatusPage extends JComponent {
    private static final int PLATE=64,ICON=64,RINGS=132,LINE_MAX=600;
    private static final double[] RADII={86,109,132};
    /** The least contrast of the disc on the page and of the rings' colour on it (the rings then fade). */
    private static final double DISC_MIN=1.05,RING_MIN=1.5;
    private static final float[] RING_ALPHA={0.7f,0.42f,0.2f};

    private PageIcons icon;private boolean fault;
    private String head="",line="";
    private List<String[]> facts=List.of();
    private JButton button;
    /** The page panel's client property naming its header: the status block centres on the area below it. */
    static final String PAGE_HEADER="patchbay.pageHeader";

    StatusPage(PageIcons icon,String head,String line){
        setOpaque(true);setLayout(null);set(icon,false,head,line);
    }
    /** The icon (its cable red when {@code fault}), the headline and the line; clears the facts and the button. */
    StatusPage set(PageIcons icon,boolean fault,String head,String line){
        this.icon=icon;this.fault=fault;this.head=head;this.line=line;facts=List.of();
        if(button!=null){remove(button);button=null;}
        getAccessibleContext().setAccessibleName(head);getAccessibleContext().setAccessibleDescription(line);
        revalidate();repaint();return this;
    }
    /** Label and value pairs, shown as a row of up to three facts under the line. */
    StatusPage facts(String... labelValue){
        List<String[]> l=new ArrayList<>();
        for(int i=0;i+1<labelValue.length;i+=2)l.add(new String[]{labelValue[i],labelValue[i+1]});
        facts=List.copyOf(l);repaint();return this;
    }
    /** The button under the facts that acts on the news (Update Map, Get Map): shown as the page's primary button. */
    StatusPage button(JButton b){
        if(button!=null)remove(button);
        button=b;if(b!=null)add(b);
        revalidate();repaint();return this;
    }

    /** Where the block goes: the circle's centre, the wrapped line, and the top of the button row. */
    private record Place(double cy,List<String> lines,int buttonY){}
    /** From the end of the text (the facts' box, or the line) to the button: the same rhythm as from the line to the facts. */
    private static final int BUTTON_GAP=34;
    private Place place(){
        int w=getWidth(),h=getHeight();
        FontMetrics hm=getFontMetrics(semibold(22)),lm=getFontMetrics(ui(14));
        List<String> lines=wrap(line,lm,Math.min(LINE_MAX,Math.max(200,w-48)));
        int text=RINGS*2+20+hm.getHeight()+10+lines.size()*21+(facts.isEmpty()?0:36+48);
        int block=text+(button==null?0:BUTTON_GAP+button.getPreferredSize().height);
        // The area: from the page header's bottom to the page's bottom, in this component's coordinates, so a
        // page with a toolbar puts the block where a page without one does.
        double top=0,bottom=h;
        for(Container a=getParent();a!=null;a=a.getParent()){
            if(a instanceof JComponent j&&j.getClientProperty(PAGE_HEADER) instanceof Component header&&header.isShowing()){
                top=SwingUtilities.convertPoint(header,0,header.getHeight(),this).y;
                bottom=SwingUtilities.convertPoint(a,0,a.getHeight(),this).y;
                break;
            }
        }
        // The icon is placed as for the plainest page (icon, headline, one line), so it and the headline sit at the
        // same place on every page; facts and a button go below. Moved up only when the block wouldn't fit.
        int plain=RINGS*2+20+hm.getHeight()+10+21;
        int y=(int)Math.round(top+(bottom-top)*0.46-plain/2.0);
        y=Math.max(8,Math.min(y,(int)bottom-block-8));
        return new Place(y+RINGS,lines,y+text+BUTTON_GAP);
    }
    @Override public void doLayout(){
        if(button==null)return;
        Dimension d=button.getPreferredSize();
        button.setBounds((int)Math.round(getWidth()/2.0-d.width/2.0),place().buttonY(),d.width,d.height);
    }

    @Override protected void paintComponent(Graphics gr){
        Graphics2D g=(Graphics2D)gr.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS,RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        int w=getWidth(),h=getHeight();
        g.setColor(WELL);g.fillRect(0,0,w,h);
        // The readability guard, against what each part is drawn on: the disc stands off the page, the icon's
        // lines and cable read on the disc, the rings on the page (faint by design, but never lost), the text on
        // the page.
        Color disc=FRAME;
        if(contrast(disc,WELL)<DISC_MIN)disc=Skins.mix(WELL,luminance(WELL)>0.4?Color.BLACK:Color.WHITE,0.08);
        Color ink=readable(TEXT,disc,ICON_MIN),accent=readable(fault?FAULT:ACCENT,disc,ICON_MIN);
        Color ring=readable(LINE,WELL,RING_MIN);
        FontMetrics hm=g.getFontMetrics(semibold(22)),lm=g.getFontMetrics(ui(14));
        Place pl=place();
        // The button follows the block as painted: laid out before the page's header showed, it would sit lower.
        if(button!=null&&button.getY()!=pl.buttonY()){Dimension d=button.getPreferredSize();button.setBounds((int)Math.round(w/2.0-d.width/2.0),pl.buttonY(),d.width,d.height);}
        List<String> lines=pl.lines();
        double cx=w/2.0,cy=pl.cy();
        g.setStroke(new BasicStroke(1f));
        for(int i=0;i<RADII.length;i++){
            g.setColor(new Color(ring.getRed(),ring.getGreen(),ring.getBlue(),Math.round(RING_ALPHA[i]*255)));
            g.draw(new Ellipse2D.Double(cx-RADII[i],cy-RADII[i],RADII[i]*2,RADII[i]*2));
        }
        g.setColor(disc);g.fill(new Ellipse2D.Double(cx-PLATE,cy-PLATE,PLATE*2,PLATE*2));
        icon.paint(g,cx-ICON/2.0,cy-ICON/2.0,ICON,ink,accent);
        int y=(int)Math.round(cy+RINGS+20);
        g.setFont(semibold(22));g.setColor(readable(TEXT,WELL,TEXT_MIN));
        centre(g,head,cx,y+hm.getAscent());
        y+=hm.getHeight()+10;
        g.setFont(ui(14));g.setColor(readable(MUTED,WELL,TEXT_MIN));
        for(String l:lines){centre(g,l,cx,y+lm.getAscent());y+=21;}
        if(!facts.isEmpty()){
            y+=36;
            int cw=Math.min(220,Math.max(150,(w-48)/facts.size())),n=facts.size();
            double x0=cx-cw*n/2.0;
            FontMetrics km=g.getFontMetrics(caps(11)),vm=g.getFontMetrics(ui(15));
            for(int i=0;i<n;i++){
                double mid=x0+cw*i+cw/2.0;
                if(i>0){g.setColor(ring);g.fillRect((int)Math.round(x0+cw*i),y,1,44);}
                g.setFont(caps(11));g.setColor(readable(DIM,WELL,TEXT_MIN));centre(g,facts.get(i)[0].toUpperCase(Locale.ROOT),mid,y+km.getAscent());
                g.setFont(ui(15));g.setColor(readable(TEXT,WELL,TEXT_MIN));centre(g,facts.get(i)[1],mid,y+18+vm.getAscent());
            }
            y+=48;
        }
        g.dispose();
    }
    private static void centre(Graphics2D g,String s,double cx,double base){
        g.drawString(s,(float)(cx-g.getFontMetrics().getStringBounds(s,g).getWidth()/2.0),(float)base);
    }
    /** Words wrapped to {@code max} px; a line break starts a new line. */
    static List<String> wrap(String s,FontMetrics m,int max){
        List<String> out=new ArrayList<>();
        for(String part:s.split("\n"))out.addAll(wrapOne(part,m,max));
        return out;
    }
    /** One paragraph wrapped, without leaving one word alone on the last line when it can be helped. */
    private static List<String> wrapOne(String s,FontMetrics m,int max){
        List<String> out=new ArrayList<>();StringBuilder cur=new StringBuilder();
        for(String word:s.split(" ")){
            String t=cur.isEmpty()?word:cur+" "+word;
            if(m.stringWidth(t)>max&&!cur.isEmpty()){out.add(cur.toString());cur=new StringBuilder(word);}else{cur=new StringBuilder(t);}
        }
        if(!cur.isEmpty())out.add(cur.toString());
        // Balance two lines so the second isn't a lone word.
        if(out.size()==2&&!out.get(1).contains(" ")){
            String all=out.get(0)+" "+out.get(1);String[] words=all.split(" ");
            for(int cut=words.length-2;cut>0;cut--){
                String a=String.join(" ",Arrays.copyOfRange(words,0,cut)),b=String.join(" ",Arrays.copyOfRange(words,cut,words.length));
                if(m.stringWidth(b)>=m.stringWidth(a)*0.4&&m.stringWidth(a)<=max){out=List.of(a,b);break;}
            }
        }
        return out;
    }
    @Override public AccessibleContext getAccessibleContext(){
        if(accessibleContext==null)accessibleContext=new AccessibleJComponent(){
            @Override public AccessibleRole getAccessibleRole(){return AccessibleRole.LABEL;}
        };
        return accessibleContext;
    }
}

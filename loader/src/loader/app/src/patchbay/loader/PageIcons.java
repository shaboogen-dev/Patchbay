package patchbay.loader;

import java.awt.*;
import java.awt.geom.*;
import java.util.*;
import java.util.List;

/**
 * The page icons, drawn like the mark ({@link PatchbayStyle#paintMark}): a 16-unit grid, ports (the mark's rings)
 * and lines 1.5 units wide in the ink colour, and one cable in the accent: 2 units wide at 64 px, 1.5 at 16 px. The sidebar shows them at 16 px,
 * a status page at 64 px.
 */
enum PageIcons {
    /** A patch point: four ports, two of them patched. */
    MODS("C|path|M4 4 C9 4 12 7 12 12",
         "L|circle|4 4 2","L|circle|12 4 2","L|circle|4 12 2","L|circle|12 12 2"),
    /** A device panel with two ports patched across it. */
    DEVICES("L|rect|1.75 3.25 12.5 9.5 1.5",
            "C|path|M5 9.25 C5 4.25 11 4.25 11 9.25",
            "L|circle|5 9.25 1.75","L|circle|11 9.25 1.75"),
    /** Two swatch ports joined by a cable, the larger one filled. */
    THEMES("C|path|M4.25 11.75 C4.25 7.5 6.5 5.25 10.5 5.25",
           "L|circle|4.25 11.75 2.5",
           "D|dot|11 5 3.5"),
    FONTS("L|path|M1.75 13.5 L5.75 2.5 L9.75 13.5",
          "L|path|M3.2 9.5 L8.3 9.5",
          "C|circle|12 11.25 2.25",
          "C|path|M14.25 8.25 L14.25 13.5"),
    ICONS("L|rect|2.25 2.25 4.75 4.75 1",
          "C|circle|11.375 4.625 2.375",
          "L|circle|4.625 11.375 2.375",
          "L|path|M9 13.75 L11.375 9 L13.75 13.75 Z"),
    /** One Bitwig version to another: two ports and a winding cable, the translation. */
    MAPS("C|path|M3.75 12.25 C3.75 5.5 12.25 10.5 12.25 3.75",
         "L|circle|3.75 12.25 2.25","L|circle|12.25 3.75 2.25"),
    /** Maps when the Bitwig isn't supported: the cable is cut. */
    MAPS_CUT("C|path|M3.75 12.25 C3.75 9.75 4.75 8.75 6.25 8.25",
             "C|path|M12.25 3.75 C12.25 6.25 11.25 7.25 9.75 7.75",
             "L|circle|3.75 12.25 2.25","L|circle|12.25 3.75 2.25"),
    /** Three ports at the corners of a triangle, joined by cables, with "!" in the middle. */
    ERRORS("C|path|M8 2.75 L13.25 12.75 L2.75 12.75 Z",
           "L|circle|8 2.75 1.75","L|circle|2.75 12.75 1.75","L|circle|13.25 12.75 1.75",
           "L|path|M8 6.75 L8 8.75","I|dot|8 10.75 0.9"),
    /** Errors with nothing to fix: the same triangle with a check. */
    ERRORS_CLEAR("C|path|M8 2.75 L13.25 12.75 L2.75 12.75 Z",
                 "L|circle|8 2.75 1.75","L|circle|2.75 12.75 1.75","L|circle|13.25 12.75 1.75",
                 "L|path|M6.25 9.25 L7.5 10.5 L9.75 7.75"),
    /** A clock whose face is a port and whose hand is a cable from the hub. */
    SESSIONS("L|circle|8 8 6.25",
             "C|path|M8 8 L8 4.25",
             "L|path|M8 8 L10.5 9.5",
             "I|dot|8 8 1.1"),
    /** Three slider tracks whose knobs are ports; one track is a cable up to its knob. */
    SETTINGS("L|path|M1.75 4 L3.25 4","L|path|M6.75 4 L14.25 4",
             "C|path|M1.75 8 L8.75 8","L|path|M12.25 8 L14.25 8",
             "L|path|M1.75 12 L4.75 12","L|path|M8.25 12 L14.25 12",
             "L|circle|5 4 1.75","L|circle|10.5 8 1.75","L|circle|6.5 12 1.75");

    /** Each part: role (L ink line, C accent cable, D accent dot, I ink dot), its shape, and the shape. */
    private record Part(char role,Shape shape){}
    private final List<Part> parts;
    PageIcons(String... specs){
        List<Part> l=new ArrayList<>();
        for(String spec:specs){String[] p=spec.split("\\|");l.add(new Part(p[0].charAt(0),shape(p[1],p[2])));}
        parts=List.copyOf(l);
    }

    /** The cable's width, in grid units, at sidebar size: the ports' line weight. */
    static final float CABLE_SMALL=1.5f;

    /** Paints the icon at (x,y), {@code size} px square: lines in {@code ink}, the cable in {@code accent}. */
    void paint(Graphics2D g,double x,double y,double size,Color ink,Color accent){
        Graphics2D m=(Graphics2D)g.create();
        m.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        m.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL,RenderingHints.VALUE_STROKE_PURE);
        m.translate(x,y);m.scale(size/16.0,size/16.0);
        // Small icons (the sidebar's 16 px) draw the cable at the line's weight, so the ports stay readable; large
        // ones keep the mark's heavier cable.
        float cableWidth=size<=24?CABLE_SMALL:2f;
        BasicStroke line=new BasicStroke(1.5f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND),cable=new BasicStroke(cableWidth,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND);
        for(Part p:parts){
            switch(p.role()){
                case 'L'->{m.setColor(ink);m.setStroke(line);m.draw(p.shape());}
                case 'C'->{m.setColor(accent);m.setStroke(cable);m.draw(p.shape());}
                case 'D'->{m.setColor(accent);m.fill(p.shape());}
                case 'I'->{m.setColor(ink);m.fill(p.shape());}
                default->{}
            }
        }
        m.dispose();
    }

    private static Shape shape(String kind,String nums){
        if(kind.equals("path"))return path(nums);
        double[] n=Arrays.stream(nums.trim().split("\\s+")).mapToDouble(Double::parseDouble).toArray();
        return switch(kind){
            case "circle","dot"->new Ellipse2D.Double(n[0]-n[2],n[1]-n[2],n[2]*2,n[2]*2);
            case "rect"->new RoundRectangle2D.Double(n[0],n[1],n[2],n[3],n[4]*2,n[4]*2);
            default->throw new IllegalArgumentException(kind);
        };
    }
    /** An SVG-style path of absolute M, L, C and Z commands. */
    private static Path2D path(String d){
        Path2D p=new Path2D.Double();
        Scanner s=new Scanner(d.replaceAll("([MLCZ])"," $1 ").trim());
        s.useLocale(Locale.ROOT);
        while(s.hasNext()){
            switch(s.next()){
                case "M"->p.moveTo(s.nextDouble(),s.nextDouble());
                case "L"->p.lineTo(s.nextDouble(),s.nextDouble());
                case "C"->p.curveTo(s.nextDouble(),s.nextDouble(),s.nextDouble(),s.nextDouble(),s.nextDouble(),s.nextDouble());
                case "Z"->p.closePath();
                default->throw new IllegalArgumentException(d);
            }
        }
        return p;
    }
}

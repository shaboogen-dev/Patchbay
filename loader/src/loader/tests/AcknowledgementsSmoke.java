package patchbay.loader;

import javax.swing.*;
import java.awt.*;
import java.lang.reflect.*;
import java.nio.file.*;

/**
 * Settings > About > Acknowledgements… over a test install: the reader shows ACKNOWLEDGEMENTS.md from its top, without
 * the file's title line, and scrolls to its end; a file that isn't UTF-8 or is missing is said in words. The file is put
 * back after. With a folder it also saves pictures (top, bottom, missing).
 *   java -cp patchbay.jar;tests patchbay.loader.AcknowledgementsSmoke <test install> [png folder]
 */
public class AcknowledgementsSmoke {
    static PatchbayWindow win;
    static JFrame frame;
    static Path pictures;
    public static void main(String[] a) throws Exception {
        Path root=Path.of(a[0]),file=root.resolve("ACKNOWLEDGEMENTS.md");
        if(!Files.exists(root.resolve("config").resolve(BmlPaths.TEST_INSTALL_MARKER)))throw new IllegalArgumentException("not a test install");
        if(a.length>1)pictures=Files.createDirectories(Path.of(a[1]));
        byte[] original=Files.readAllBytes(file);
        try{
            SwingUtilities.invokeAndWait(()->{try{
                PatchbayStyle.install();win=new PatchbayWindow(new BmlService(new BmlPaths(root)));win.show();
                frame=PatchbayScreenshot.frame(win);
            }catch(Exception e){throw new RuntimeException(e);}});
            Thread.sleep(2500);
            String[] lines=new String(original,java.nio.charset.StandardCharsets.UTF_8).split("\\R+");
            JScrollBar bar=open("acknowledgements-top");
            String shown=text();
            check(lines[0].equals("# Acknowledgements")&&!shown.contains("Acknowledgements"),"the title is only in the reader's bar");
            for(int i=1;i<lines.length;i++)check(shown.contains(lines[i].strip().replace("*","")),"shown as written: "+lines[i]);
            check(shown.contains("\u2019"),"curly apostrophes");
            check(split().isEmpty(),"no line break after a curly apostrophe: "+split());
            check(bar.getValue()==0,"starts at the top");
            check(bar.getMaximum()>bar.getVisibleAmount(),"scrolls at "+frame.getSize());
            for(int w=1250;w>=980;w-=15){  // other line lengths, to the narrowest window
                int width=w;SwingUtilities.invokeAndWait(()->{frame.setSize(width,835);frame.validate();});
                Thread.sleep(60);check(split().isEmpty(),"no line break after a curly apostrophe at "+w+": "+split());
            }
            SwingUtilities.invokeAndWait(()->{frame.setSize(1250,835);frame.validate();});Thread.sleep(300);
            SwingUtilities.invokeAndWait(()->bar.setValue(bar.getMaximum()));
            save("acknowledgements-bottom");
            check(bar.getValue()+bar.getVisibleAmount()==bar.getMaximum(),"scrolls to its end");
            Files.write(file,new byte[]{'a',(byte)0xff,'b'});
            open(null);check(text().contains("ACKNOWLEDGEMENTS.md in Patchbay's folder can't be read."),"not UTF-8: "+text());
            Files.delete(file);
            open("acknowledgements-missing");check(text().contains("ACKNOWLEDGEMENTS.md isn't in Patchbay's folder."),"missing: "+text());
        }catch(Throwable failed){failed.printStackTrace();Files.write(file,original);System.exit(1);}  // the window would keep it running
        Files.write(file,original);
        System.out.println("ACKNOWLEDGEMENTS_SMOKE_OK");
        System.exit(0);
    }
    /** Presses the button on Settings and returns the reader's scroll bar. */
    static JScrollBar open(String picture) throws Exception {
        SwingUtilities.invokeAndWait(()->{try{
            Method back=PatchbayWindow.class.getDeclaredMethod("closeReader");back.setAccessible(true);back.invoke(win);
            PatchbayScreenshot.activate(win,"SETTINGS");
            JButton b=find(frame.getContentPane(),JButton.class,x->"Acknowledgements…".equals(x.getText()));
            check(b!=null,"the button is on Settings");b.doClick();
        }catch(Exception e){throw new RuntimeException(e);}});
        Thread.sleep(800);
        if(picture!=null)save(picture);
        return find(reader(),JScrollPane.class,x->true).getVerticalScrollBar();
    }
    static Container reader() throws Exception {return (Container)PatchbayScreenshot.field(win,"reader");}
    static String text() throws Exception {
        JEditorPane p=find(reader(),JEditorPane.class,x->true);
        return p.getDocument().getText(0,p.getDocument().getLength());
    }
    /** The words whose letters after a curly apostrophe are on another line. */
    static java.util.List<String> split() throws Exception {
        java.util.List<String> out=new java.util.ArrayList<>();
        SwingUtilities.invokeAndWait(()->{try{
            JEditorPane p=find(reader(),JEditorPane.class,x->true);String t=text();
            for(int i=t.indexOf('\u2019');i>=0;i=t.indexOf('\u2019',i+1))
                if(i+1<t.length()&&Character.isLetter(t.charAt(i+1))&&p.modelToView2D(i).getY()!=p.modelToView2D(i+1).getY())
                    out.add(t.substring(Math.max(0,i-12),i+2));
        }catch(Exception e){throw new RuntimeException(e);}});
        return out;
    }
    static void save(String name) throws Exception {
        if(pictures!=null)PatchbayScreenshot.save(frame,pictures.resolve(name+".png"));
    }
    static <T> T find(Container c,Class<T> type,java.util.function.Predicate<T> test){
        for(Component x:c.getComponents()){
            if(type.isInstance(x)&&test.test(type.cast(x)))return type.cast(x);
            if(x instanceof Container inner){T t=find(inner,type,test);if(t!=null)return t;}
        }
        return null;
    }
    static void check(boolean ok,String what){if(!ok)throw new AssertionError(what);}
}

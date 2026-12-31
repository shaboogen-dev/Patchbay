package patchbay.loader;

import java.awt.*;
import java.io.File;
import java.lang.reflect.Method;
import java.nio.file.*;
import java.util.*;
import java.util.List;

/**
 * Opens files and folders with the system's own dialog. Windows: its current Open dialog (IFileOpenDialog,
 * through {@code WindowsFileDialog}), which also picks folders. macOS: java.awt.FileDialog, which is the
 * system's NSOpenPanel (folders through apple.awt.fileDialogForDirectories). Linux: java.awt.FileDialog,
 * which is GTK's dialog. When the Windows dialog can't be shown (an older Java, or any failure) the AWT
 * dialog is used there too. Each picker remembers the folder it last opened from while the window runs;
 * the first time it starts in the given folder, else the user's Downloads, else their home folder. The AWT
 * dialog can't select a folder on Windows and Linux, so there the user opens the folder and accepts the
 * name it offers.
 */
final class NativeFilePicker {
    private NativeFilePicker(){}
    private static final Map<String,Path> lastFolders=new HashMap<>();

    /** The chosen file, or null if the dialog was cancelled. {@code extension} filters the
     *  list (e.g. "zip"), or is null for any file. */
    static Path open(Frame owner,String key,String title,String extension,Path preferredFolder){
        Path folder=startFolder(key,preferredFolder);
        List<Path> win=windows(title,folder,false,false,extension);
        if(win!=NO_WINDOWS_DIALOG){
            if(win==null||win.isEmpty())return null;
            return remember(key,win.get(0),win.get(0).getParent());
        }
        FileDialog dialog=new FileDialog(owner,title,FileDialog.LOAD);
        if(folder!=null)dialog.setDirectory(folder.toString());
        filter(dialog,extension);
        dialog.setVisible(true);
        String name=dialog.getFile(),dir=dialog.getDirectory();
        dialog.dispose();
        if(name==null||dir==null)return null;
        Path chosen=Path.of(dir,name);
        return remember(key,chosen,chosen.getParent());
    }

    /** The chosen files, several at once; empty if the dialog was cancelled. */
    static List<Path> openMany(Frame owner,String key,String title,String extension){
        Path folder=startFolder(key,null);
        List<Path> win=windows(title,folder,false,true,extension);
        List<Path> chosen=new ArrayList<>();
        if(win!=NO_WINDOWS_DIALOG){
            if(win!=null)chosen.addAll(win);
        }else{
            FileDialog dialog=new FileDialog(owner,title,FileDialog.LOAD);
            dialog.setMultipleMode(true);
            if(folder!=null)dialog.setDirectory(folder.toString());
            filter(dialog,extension);
            dialog.setVisible(true);
            File[] files=dialog.getFiles();
            dialog.dispose();
            for(File f:files)chosen.add(f.toPath());
        }
        if(!chosen.isEmpty())remember(key,null,chosen.get(0).getParent());
        return chosen;
    }

    /** The chosen folder, or null if the dialog was cancelled. */
    static Path openFolder(Frame owner,String key,String title){
        Path folder=startFolder(key,null);
        List<Path> win=windows(title,folder,true,false,null);
        if(win!=NO_WINDOWS_DIALOG){
            if(win==null||win.isEmpty())return null;
            return remember(key,win.get(0),win.get(0));
        }
        FileDialog dialog=new FileDialog(owner,title,FileDialog.LOAD);
        if(folder!=null)dialog.setDirectory(folder.toString());
        boolean mac=BmlPaths.MAC;
        if(mac)System.setProperty("apple.awt.fileDialogForDirectories","true");
        else dialog.setFile("Use this folder");
        try{
            dialog.setVisible(true);
        }finally{
            if(mac)System.clearProperty("apple.awt.fileDialogForDirectories");
        }
        String name=dialog.getFile(),dir=dialog.getDirectory();
        dialog.dispose();
        if(name==null||dir==null)return null;
        // macOS returns the folder itself. Elsewhere: the offered name, or a file picked by accident,
        // stands for the folder it was accepted in; a folder's name typed in stands for that folder.
        Path named=Path.of(dir,name);
        Path chosen=Files.isDirectory(named)?named:Path.of(dir);
        return remember(key,chosen,chosen);
    }

    private static Path remember(String key,Path chosen,Path folder){
        if(folder!=null)lastFolders.put(key,folder);
        return chosen;
    }
    private static void filter(FileDialog dialog,String extension){
        if(extension==null)return;
        String suffix="."+extension.toLowerCase(Locale.ROOT);
        // Windows ignores FilenameFilter and filters by the pattern in the name box;
        // other platforms do the reverse. Set both.
        dialog.setFilenameFilter((dir,name)->name.toLowerCase(Locale.ROOT).endsWith(suffix));
        if(BmlPaths.WINDOWS)dialog.setFile("*"+suffix);
    }

    /** Stands for "the Windows dialog wasn't used": not on Windows, or it couldn't be shown. */
    private static final List<Path> NO_WINDOWS_DIALOG=List.of();
    /** Once the Windows dialog has failed, the AWT one is used for the rest of the run. */
    private static boolean windowsFailed;

    /**
     * The Windows dialog, reached by reflection (it is compiled for Java 22, the rest of the window for 21):
     * the chosen paths, null when cancelled, or {@link #NO_WINDOWS_DIALOG}. It runs on its own thread while
     * a secondary loop keeps the window painting; the dialog blocks the window as a modal one does.
     */
    @SuppressWarnings("unchecked")
    private static List<Path> windows(String title,Path folder,boolean folders,boolean multiple,String extension){
        if(!BmlPaths.WINDOWS||windowsFailed)return NO_WINDOWS_DIALOG;
        Object[] out=new Object[1];
        try{
            Method pick=Class.forName("patchbay.loader.WindowsFileDialog").getDeclaredMethod("pick",
                String.class,Path.class,boolean.class,boolean.class,String.class);
            pick.setAccessible(true);
            SecondaryLoop loop=Toolkit.getDefaultToolkit().getSystemEventQueue().createSecondaryLoop();
            Thread t=new Thread(()->{
                try{out[0]=pick.invoke(null,title,folder,folders,multiple,extension);}
                catch(Throwable e){out[0]=e;}
                finally{loop.exit();}
            },"File dialog");
            t.setDaemon(true);t.start();
            if(!loop.enter())t.join();
        }catch(Throwable e){out[0]=e;}
        if(out[0] instanceof Throwable e){
            windowsFailed=true;
            System.err.println("The Windows file dialog couldn't be shown, so Java's is used: "+e);
            return NO_WINDOWS_DIALOG;
        }
        return (List<Path>)out[0];
    }

    private static Path startFolder(String key,Path preferred){
        Path home=Path.of(System.getProperty("user.home",""));
        for(Path p:new Path[]{lastFolders.get(key),preferred,home.resolve("Downloads"),home})
            if(p!=null&&Files.isDirectory(p))return p;
        return null;
    }
}

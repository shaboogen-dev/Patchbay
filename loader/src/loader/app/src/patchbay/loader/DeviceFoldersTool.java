package patchbay.loader;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;

/**
 * The folders the framework declaring the "device-folders" tool (Framework: Nitro
 * Devices) scans for the user's own devices. Patchbay only edits the list, from that framework's
 * selection bar ("Device folders…"): finding the devices and reading them is the framework's, at
 * each start of Bitwig. A listed folder that is gone or can't be read is a problem: while the
 * framework is ticked, Load is blocked until the folder is back or removed from the list.
 */
final class DeviceFoldersTool implements BmlTools.Tool {
    static final String ID="device-folders";

    private static final String REQUIRES="Framework: Nitro Devices";

    @Override public String name(){return "Device Folders";}

    @Override public String unavailable(Path modsRoot){
        try{if(FolderListConfig.find(modsRoot,ID)!=null)return null;}catch(IOException unreadable){}
        return name()+" needs "+REQUIRES+", which isn't installed.";
    }

    /** The list of the installed mod declaring the tool, or null when none does. */
    static FolderListConfig config(Path modsRoot){
        try{return FolderListConfig.find(modsRoot,ID);}catch(IOException unreadable){return null;}
    }

    /** A list that can't be read has no folders to check; the dialog says so. */
    @Override public List<BmlTools.Problem> problems(Path modsRoot){
        try{
            FolderListConfig config=FolderListConfig.find(modsRoot,ID);
            if(config==null)return List.of();
            return problems(config,config.checkListed(new LinkedHashSet<>(config.read())));
        }catch(IOException unreadable){return List.of();}
    }
    List<BmlTools.Problem> problems(FolderListConfig config,Map<String,FolderListConfig.FolderState> states){
        List<BmlTools.Problem> problems=new ArrayList<>();
        for(var state:states.entrySet()){
            String folder=state.getKey();
            if(state.getValue()==FolderListConfig.FolderState.OK)continue;
            boolean missing=state.getValue()==FolderListConfig.FolderState.MISSING;
            problems.add(new BmlTools.Problem(name(),config.modId,new PackageInventory.Issue(
                missing?"DEVICE_FOLDER_MISSING":"DEVICE_FOLDER_UNREADABLE",PackageInventory.Severity.BLOCKING,config.directory,
                missing?"Device folder not found: "+folder:"Device folder can't be read: "+folder,
                missing?"Reconnect or restore the folder, or remove it from the device folders."
                    :"Give your user access to the folder, or remove it from the device folders."),folder));
        }
        return problems;
    }

    /** Add Folder: {@code folder} at the end of the list, saved as {@link FolderListConfig#saved} says (absolute, or
     *  relative to one of Patchbay's folders). Returns the entry as listed, or null when the folder is listed already,
     *  in any form. A folder that isn't there is refused. */
    static String add(FolderListConfig config,Path folder) throws IOException {
        Path absolute=folder.toAbsolutePath().normalize();
        if(!Files.isDirectory(absolute))throw new NoSuchFileException(absolute.toString(),null,"not a folder");
        String entry=config.saved(absolute);
        List<String> current=config.read();
        for(String listed:current)if(config.names(listed,absolute)){config.own(listed);return null;}
        List<String> next=new ArrayList<>(current);next.add(entry);config.write(next);
        return entry;
    }
    /** Remove: the entry written as {@code folder}, or else the one naming the same absolute folder (whichever form
     *  either is in). Returns the entry removed, or null when none is listed. Gone folders can be removed too. */
    static String remove(FolderListConfig config,String folder) throws IOException {
        List<String> current=config.read();
        String entry=listed(config,current,folder);
        if(entry==null)return null;
        List<String> next=new ArrayList<>(current);next.remove(entry);config.write(next);
        return entry;
    }

    /** The entry in {@code current} that {@code folder} names: written as it, or read to the same absolute path. Null when none. */
    static String listed(FolderListConfig config,List<String> current,String folder){
        if(current.contains(folder))return folder;
        String full=config.absolute(folder);
        if(full==null)return null;
        try{
            Path absolute=Path.of(full).toAbsolutePath().normalize();
            for(String l:current)if(config.names(l,absolute))return l;
        }catch(InvalidPathException ignored){}
        return null;
    }

    @Override public String resolveLabel(){return "Remove Folder";}

    @Override public void resolve(Path modsRoot,BmlTools.Problem problem) throws IOException {
        FolderListConfig config=FolderListConfig.find(modsRoot,ID);
        if(config==null)throw new IOException(REQUIRES+" isn't installed.");
        List<String> next=new ArrayList<>(config.read());next.removeIf(problem.subject()::equals);
        config.write(next);
    }
}

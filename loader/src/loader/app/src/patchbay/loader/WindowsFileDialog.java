package patchbay.loader;

import java.lang.foreign.*;
import java.lang.invoke.MethodHandle;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Windows: the system's own file and folder picker (IFileOpenDialog, Windows Vista and later), through the
 * Foreign Function API, as {@link DarkTitleBar} reaches the title bar. Compiled with --release 22, and reached
 * by reflection ({@link NativeFilePicker}), so the rest of the window still runs on Java 21. Returns null when
 * the dialog is cancelled; throws when it can't be shown, and the caller then uses Java's own dialog. Call it
 * off the event thread: it joins a single-threaded COM apartment and blocks until the dialog closes. The dialog
 * belongs to this process's window in front (the one whose button opened it), which it blocks while open.
 */
final class WindowsFileDialog {
    private WindowsFileDialog(){}

    static final int FOS_PICKFOLDERS=0x20,FOS_FORCEFILESYSTEM=0x40,FOS_ALLOWMULTISELECT=0x200,FOS_PATHMUSTEXIST=0x800,FOS_FILEMUSTEXIST=0x1000;
    private static final int CANCELLED=0x800704C7;
    private static final int SIGDN_FILESYSPATH=0x80058000;

    /**
     * @param title the dialog's title
     * @param folder where it opens, or null
     * @param folders pick folders rather than files
     * @param multiple allow more than one
     * @param extension the files it lists, e.g. "zip" (with "All files" to switch to), or null for every file
     */
    static List<Path> pick(String title,Path folder,boolean folders,boolean multiple,String extension) throws Throwable {
        String name=null,spec=null;
        if(extension!=null){String e=extension.toLowerCase(java.util.Locale.ROOT);name=e.toUpperCase(java.util.Locale.ROOT)+" files";spec="*."+e;}
        return run(title,folder,folders,multiple,name,spec);
    }

    private static final Linker L=Linker.nativeLinker();
    private static final ValueLayout.OfInt I=ValueLayout.JAVA_INT;
    private static final AddressLayout A=ValueLayout.ADDRESS;

    private static MethodHandle fn(SymbolLookup lib,String name,FunctionDescriptor d){return L.downcallHandle(lib.find(name).orElseThrow(),d);}
    /** A COM object's method: slot {@code slot} of its vtable. */
    private static MethodHandle method(MemorySegment object,int slot,FunctionDescriptor d){
        MemorySegment vtable=object.reinterpret(A.byteSize()).get(A,0).reinterpret((slot+1)*A.byteSize());
        return L.downcallHandle(vtable.getAtIndex(A,slot),d);
    }
    private static void release(MemorySegment object) throws Throwable {
        if(object.address()!=0){int n=(int)method(object,2,FunctionDescriptor.of(I,A)).invokeExact(object);}
    }
    private static void check(int hr,String what){if(hr<0)throw new IllegalStateException(what+" failed: 0x"+Integer.toHexString(hr));}
    private static MemorySegment guid(Arena arena,String g){
        // {xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx} as the GUID struct: Data1 (LE int), Data2, Data3 (LE shorts), Data4 (8 bytes)
        String h=g.replace("-","");
        MemorySegment s=arena.allocate(16);
        s.set(ValueLayout.JAVA_INT_UNALIGNED,0,(int)Long.parseLong(h.substring(0,8),16));
        s.set(ValueLayout.JAVA_SHORT_UNALIGNED,4,(short)Integer.parseInt(h.substring(8,12),16));
        s.set(ValueLayout.JAVA_SHORT_UNALIGNED,6,(short)Integer.parseInt(h.substring(12,16),16));
        for(int i=0;i<8;i++)s.set(ValueLayout.JAVA_BYTE,8+i,(byte)Integer.parseInt(h.substring(16+2*i,18+2*i),16));
        return s;
    }
    private static MemorySegment wide(Arena arena,String s){return arena.allocateFrom(s,StandardCharsets.UTF_16LE);}

    private static List<Path> run(String title,Path folder,boolean folders,boolean multiple,String filterName,String filterSpec) throws Throwable {
        try(Arena arena=Arena.ofConfined()){
            SymbolLookup ole32=SymbolLookup.libraryLookup("ole32",arena),shell32=SymbolLookup.libraryLookup("shell32",arena),user32=SymbolLookup.libraryLookup("user32",arena);
            int init=(int)fn(ole32,"CoInitializeEx",FunctionDescriptor.of(I,A,I)).invokeExact(MemorySegment.NULL,0x2|0x4);
            try{
                MemorySegment ptr=arena.allocate(A);
                check((int)fn(ole32,"CoCreateInstance",FunctionDescriptor.of(I,A,A,I,A,A)).invokeExact(
                    guid(arena,"DC1C5A9C-E88A-4dde-A5A1-60F82A20AEF7"),MemorySegment.NULL,1,guid(arena,"d57c7288-d4ad-4768-be02-9d969532d960"),ptr),"CoCreateInstance");
                MemorySegment dialog=ptr.get(A,0);
                try{
                    MemorySegment opts=arena.allocate(I);
                    check((int)method(dialog,10,FunctionDescriptor.of(I,A,A)).invokeExact(dialog,opts),"GetOptions");
                    int o=opts.get(I,0)|FOS_FORCEFILESYSTEM|FOS_PATHMUSTEXIST|(folders?FOS_PICKFOLDERS:FOS_FILEMUSTEXIST)|(multiple?FOS_ALLOWMULTISELECT:0);
                    check((int)method(dialog,9,FunctionDescriptor.of(I,A,I)).invokeExact(dialog,o),"SetOptions");
                    if(title!=null)check((int)method(dialog,17,FunctionDescriptor.of(I,A,A)).invokeExact(dialog,wide(arena,title)),"SetTitle");
                    if(!folders&&filterName!=null){
                        MemorySegment spec=arena.allocate(A.byteSize()*4);
                        spec.setAtIndex(A,0,wide(arena,filterName+" ("+filterSpec+")"));spec.setAtIndex(A,1,wide(arena,filterSpec));
                        spec.setAtIndex(A,2,wide(arena,"All files (*.*)"));spec.setAtIndex(A,3,wide(arena,"*.*"));
                        check((int)method(dialog,4,FunctionDescriptor.of(I,A,I,A)).invokeExact(dialog,2,spec),"SetFileTypes");
                    }
                    if(folder!=null){
                        MemorySegment item=arena.allocate(A);
                        int hr=(int)fn(shell32,"SHCreateItemFromParsingName",FunctionDescriptor.of(I,A,A,A,A)).invokeExact(
                            wide(arena,folder.toAbsolutePath().toString()),MemorySegment.NULL,guid(arena,"43826d1e-e718-42ee-bc55-a1e261c37bfe"),item);
                        if(hr>=0){
                            MemorySegment it=item.get(A,0);
                            try{check((int)method(dialog,12,FunctionDescriptor.of(I,A,A)).invokeExact(dialog,it),"SetFolder");}finally{release(it);}
                        }
                    }
                    // The window in front, if it is this process's.
                    MemorySegment owner=(MemorySegment)fn(user32,"GetForegroundWindow",FunctionDescriptor.of(A)).invokeExact();
                    MemorySegment pid=arena.allocate(I);
                    int thread=(int)fn(user32,"GetWindowThreadProcessId",FunctionDescriptor.of(I,A,A)).invokeExact(owner,pid);
                    if(owner.address()==0||pid.get(I,0)!=(int)ProcessHandle.current().pid())owner=MemorySegment.NULL;
                    int shown=(int)method(dialog,3,FunctionDescriptor.of(I,A,A)).invokeExact(dialog,owner);
                    if(shown==CANCELLED)return null;
                    check(shown,"Show");
                    MemorySegment results=arena.allocate(A);
                    check((int)method(dialog,27,FunctionDescriptor.of(I,A,A)).invokeExact(dialog,results),"GetResults");
                    MemorySegment array=results.get(A,0);
                    try{
                        MemorySegment count=arena.allocate(I);
                        check((int)method(array,7,FunctionDescriptor.of(I,A,A)).invokeExact(array,count),"GetCount");
                        List<Path> paths=new ArrayList<>();
                        MethodHandle free=fn(ole32,"CoTaskMemFree",FunctionDescriptor.ofVoid(A));
                        for(int i=0;i<count.get(I,0);i++){
                            MemorySegment item=arena.allocate(A);
                            check((int)method(array,8,FunctionDescriptor.of(I,A,I,A)).invokeExact(array,i,item),"GetItemAt");
                            MemorySegment it=item.get(A,0);
                            try{
                                MemorySegment name=arena.allocate(A);
                                check((int)method(it,5,FunctionDescriptor.of(I,A,I,A)).invokeExact(it,SIGDN_FILESYSPATH,name),"GetDisplayName");
                                MemorySegment w=name.get(A,0);
                                try{paths.add(Path.of(w.reinterpret(Long.MAX_VALUE).getString(0,StandardCharsets.UTF_16LE)));}
                                finally{free.invokeExact(w);}
                            }finally{release(it);}
                        }
                        return paths;
                    }finally{release(array);}
                }finally{release(dialog);}
            }finally{
                if(init>=0)fn(ole32,"CoUninitialize",FunctionDescriptor.ofVoid()).invokeExact();
            }
        }
    }
}

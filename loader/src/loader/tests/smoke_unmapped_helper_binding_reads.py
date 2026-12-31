#!/usr/bin/env python3
"""Verify that helper-requested BML_MOD_CONFIG keys of unmapped targets fail closed.
Builds two synthetic helper jars and calls the preparer's scan by reflection; does not load Bitwig or execute mods.
"""
import os,pathlib,subprocess,tempfile
root=pathlib.Path(__file__).resolve().parents[2]
source='''
import java.nio.file.*;
import java.lang.reflect.*;
import java.util.*;
public class MissingBindingProbe {
    static Object newInstance(String name,Object... args) throws Exception {
        Class<?> type=Class.forName(name);
        for(Constructor<?> ctor:type.getDeclaredConstructors())if(ctor.getParameterCount()==args.length){
            ctor.setAccessible(true);return ctor.newInstance(args);
        }
        throw new AssertionError(name);
    }
    static List<?> scan(String jar, String... ids) throws Exception {
        Class<?> type=Class.forName("patchbay.loader.JavaPreparer$Mod");
        Constructor<?> ctor=type.getDeclaredConstructor();ctor.setAccessible(true);
        Object mod=ctor.newInstance();
        Field field=type.getDeclaredField("helperJar");field.setAccessible(true);field.set(mod,Path.of(jar));
        field=type.getDeclaredField("targets");field.setAccessible(true);
        @SuppressWarnings("unchecked") Map<String,Object> targets=(Map<String,Object>)field.get(mod);
        for(String id:ids)targets.put(id,newInstance("patchbay.loader.JavaPreparer$Resolved","UNMAPPED",null,null));
        Class<?> preparer=Class.forName("patchbay.loader.JavaPreparer");
        Method method=preparer.getDeclaredMethod("missingHelperBindingReads",type);method.setAccessible(true);
        return (List<?>)method.invoke(null,mod);
    }
    public static void main(String[] a) throws Exception {
        List<?> bad=scan(a[0],"settings.shortcuts.column.set_index","settings.shortcuts.column.set_width","action.object.get_id");
        if(!bad.equals(List.of("settings.shortcuts.column.set_index","settings.shortcuts.column.set_width")))
            throw new AssertionError("Helper binding reads were not detected: "+bad);
        List<?> good=scan(a[1],"timeline.action.remove_time","action.object.base.icon_resource_storage");
        if(!good.isEmpty())throw new AssertionError("Unexpected helper key: "+good);
        System.out.println("PASS: helper-requested unmapped keys are detected; declarations a helper doesn't read stay optional");
    }
}
'''
# Helpers read their bindings as BML_MOD_CONFIG properties: "<target>.name", "<target>.owner" and so on.
READS='''package demo; public class Reads {
    public static String index(java.util.Properties p){return p.getProperty("settings.shortcuts.column.set_index.name");}
    public static String width(java.util.Properties p){return p.getProperty("settings.shortcuts.column.set_width.owner");}
}'''
QUIET='''package demo; public class Quiet {
    public static String label(){return "timeline.action.remove_time";}
}'''
with tempfile.TemporaryDirectory(prefix='bml-binding-audit-') as td:
    folder=pathlib.Path(td); (folder/'MissingBindingProbe.java').write_text(source)
    app=root/'loader/app/patchbay.jar'
    def run(*cmd):
        p=subprocess.run([str(v) for v in cmd],text=True,capture_output=True)
        if p.returncode:raise AssertionError(f'{cmd}\n{p.stdout}\n{p.stderr}')
        return p.stdout
    jars=[]
    for name,body in (('Reads',READS),('Quiet',QUIET)):
        src=folder/'helpers'/name/'demo';src.mkdir(parents=True);(src/f'{name}.java').write_text(body)
        run('javac','--release','21','-d',folder/'classes'/name,src/f'{name}.java')
        jars.append(folder/f'{name}.jar');run('jar','cf',jars[-1],'-C',folder/'classes'/name,'.')
    run('javac','-cp',app,'-d',folder,folder/'MissingBindingProbe.java')
    print(run('java','-cp',f'{folder}{os.pathsep}{app}','MissingBindingProbe',*jars).strip())

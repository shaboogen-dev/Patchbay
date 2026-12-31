#!/usr/bin/env python3
"""Parts built against other Bitwig builds (loader 0.37.0-dev.1), a common jar, Bml.part, beta versions and the
minimum loader.

A synthetic mod "parts" has:
  common.jar   Ops (an interface) and Shared (state), naming no Bitwig class
  main part    built against windows-6.1.4: ENTRY hooks on Foo.tick: always (every version), old-greet (before 6.2)
  part 6.2     built against windows-6.2-b1, for 6.2 and later (betas included): ENTRY hook new-greet on Foo.tick,
               which uses Neu (a class only "6.2" has), and provides Ops with PartOps.

  1. On "Bitwig 6.2 Beta 1" (map version 6.2-b1) both parts load: the main part translated from 6.1.4, the 6.2 part
     as written (EXACT). old-greet is skipped; always finds the part through Bml.part and Bml.forVersions("6.2");
     the 6.2 part reads the state the main part's hook left in the common jar.
  2. On "Bitwig 6.1.10" only the main part loads (PART_SKIPPED_FOR_VERSION), old-greet applies, Bml.part isn't asked.
  3. On "Bitwig 6.2" (release) whose map has no remap from 6.2-b1, the mod isn't available, the reason naming its part.
  4. A mod whose parts don't cover the version isn't available: "it has no part for Bitwig 6.1.10".
  5. A mod that needs a newer loader (loader.min_version, or a requires entry for "patchbay") is refused in words;
     a met "patchbay" requirement isn't a mod to find; a version the rule can't read is refused in words.

Run from a release folder: python loader/tests/smoke_parts.py (JDK 21+ on PATH). Temporary installs with
config/portable only. Prints PARTS_OK.
"""
from pathlib import Path
import json,os,shutil,subprocess,tempfile
from smoke_java_preparer import ENV,SRC,install,bitwig,builds,remap

def run(*args,ok=True,env=None):
    p=subprocess.run([str(a) for a in args],stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True,env=env)
    if ok and p.returncode:raise AssertionError(f"Command {args} failed {p.returncode}:\n{p.stdout}")
    return p

def write(path,text):
    path.parent.mkdir(parents=True,exist_ok=True);path.write_text(text);return path

API=SRC/'loader/api/patchbay-api.jar'
TICK={'kind':'method','owner':'Foo','name':'tick','descriptor':'()V'}

def hook(i,target,method,r=None):
    return {'id':i,'transform':'INSERT_AT_ENTRY','target':target,'bridge':{'method':method,'descriptor':'()V','args':[]},
            **({'bitwig_versions':r} if r else {})}

def manifest(main_range=None,part_range={'from':'6.2'},loader_min=None,part_built='6.2-b1'):
    m={'manifest_version':2,'mod':{'id':'parts','name':'Parts','version':'1.0.0','author':'Test','description':'Synthetic parts test'},
       'built_against':{'bitwig_version':'6.1.4','platform':'windows','architecture':'x64'},
       'helper':{'jar':'helper.jar','class':'Bridge'},
       'common':{'jar':'common.jar'},
       'targets':{'tick':TICK},
       'hooks':[hook('always','tick','always'),hook('old-greet','tick','old',{'before':'6.2'})],
       'trace_targets':[],
       'parts':[{'id':'bitwig-6.2','bitwig_versions':part_range,
                 'built_against':{'bitwig_version':part_built,'platform':'windows','architecture':'x64'},
                 'helper':{'jar':'parts/bitwig-6.2/helper.jar','class':'PartBridge'},
                 'targets':{'tick-62':TICK},'hooks':[hook('new-greet','tick-62','neu')],
                 'provides':{'Ops':'PartOps'}}]}
    if main_range:m['bitwig_versions']=main_range
    if loader_min:m['loader']={'min_version':loader_min}
    return m

def prepare(tmp,name,version,has_neu,man,sources=('windows-6.1.4',),remaps=('windows-6.1.4',)):
    """A temporary install for runtime windows-<version>; returns (output, return code, (base, loader, bin))."""
    base=tmp/name;base.mkdir()
    root,loader,mods=install(base);bin=bitwig(base)
    shutil.copytree(tmp/'vendor62' if has_neu else tmp/'vendor61',base/'jarclasses')
    run('jar','cf',bin/'bitwig.jar','-C',base/'jarclasses','.')
    builds(loader,bin/'bitwig.jar','windows-'+version,others=[s for s in sources if s!='windows-'+version])
    for s in remaps:
        if s!='windows-'+version:
            remap(loader,[('C','Foo','Foo'),('M','Foo','tick','()V','Foo','tick','()V'),('M','Foo','<init>','()V','Foo','<init>','()V')],
                  source=s,target='windows-'+version)
    mod=mods/'parts';mod.mkdir()
    shutil.copy(tmp/'helper.jar',mod/'helper.jar');shutil.copy(tmp/'common.jar',mod/'common.jar')
    write(mod/'parts/bitwig-6.2/x','');(mod/'parts/bitwig-6.2/x').unlink()
    shutil.copy(tmp/'part.jar',mod/'parts/bitwig-6.2/helper.jar')
    (mod/'mod.json').write_text(json.dumps(man))
    p=run('java','-cp',loader/'app/patchbay.jar','patchbay.loader.JavaPreparer','--loader-root',loader,'--bitwig-bin',bin,'--mods-root',mods,
          ok=False,env={**ENV,'PATCHBAY_PREPARE_FRESH':'1'})
    return p.stdout,p.returncode,(base,loader,bin)

def execute(base,loader,bin):
    rt=loader/'mod-runtime'
    write(base/'driver-src/Main.java','public class Main { public static void main(String[] a) { new Foo().tick(); } }')
    run('javac','-cp',bin/'bitwig.jar','-d',base/'driver',base/'driver-src/Main.java')
    cp=os.pathsep.join(map(str,[rt/'deep-verify-replacements.jar',rt/'helper.jar',bin/'bitwig.jar',base/'driver']))
    return run('java','-Xverify:all','-cp',cp,'Main',env={**ENV,'BML_MOD_CONFIG':str(rt/'mod-bindings.properties')}).stdout.splitlines()

T=Path(tempfile.mkdtemp(prefix='bml-parts-'))
try:
    # Bitwig 6.1 has Foo; "6.2" also has Neu.
    write(T/'v61/Foo.java','public class Foo { public void tick() { System.out.println("tick"); } }')
    write(T/'v62/Foo.java','public class Foo { public void tick() { System.out.println("tick"); } }')
    write(T/'v62/Neu.java','public class Neu { public String value() { return "neu"; } }')
    run('javac','--release','21','-d',T/'vendor61',T/'v61/Foo.java')
    run('javac','--release','21','-d',T/'vendor62',T/'v62/Foo.java',T/'v62/Neu.java')
    # common: no Bitwig names (compiled with no Bitwig classes on the classpath)
    write(T/'c/Ops.java','public interface Ops { String say(); }')
    write(T/'c/Shared.java','public final class Shared { public static volatile int calls; }')
    run('javac','--release','21','-d',T/'cc',T/'c/Ops.java',T/'c/Shared.java')
    run('jar','cf',T/'common.jar','-C',T/'cc','.')
    # main part: against "6.1.4" (Foo only) and the common jar
    write(T/'m/Bridge.java','import bml.api.Bml; public class Bridge {'
        ' public static void always() { Shared.calls++; System.out.println("always:"+(Bml.forVersions("6.2","")?Bml.part(Ops.class).say():"no part")); }'
        ' public static void old() { System.out.println("old"); } }')
    run('javac','--release','21','-cp',os.pathsep.join(map(str,[T/'cc',API,T/'vendor61'])),'-d',T/'mc',T/'m/Bridge.java')
    run('jar','cf',T/'helper.jar','-C',T/'mc','.')
    # 6.2 part: against "6.2-b1" (Neu) and the common jar
    write(T/'p/PartBridge.java','public class PartBridge { public static void neu() { System.out.println("new:"+new Neu().value()+":calls="+Shared.calls); } }')
    write(T/'p/PartOps.java','public class PartOps implements Ops { public String say() { return "6.2 part"; } }')
    run('javac','--release','21','-cp',os.pathsep.join(map(str,[T/'cc',API,T/'vendor62'])),'-d',T/'pc',T/'p/PartBridge.java',T/'p/PartOps.java')
    run('jar','cf',T/'part.jar','-C',T/'pc','.')

    out,rc,(base,loader,bin)=prepare(T,'b1','6.2-b1',True,manifest())
    assert rc==0 and 'PREPARE_OK' in out,out
    assert 'HOOK_SKIPPED_FOR_VERSION parts::old-greet: for Bitwig before 6.2, not 6.2-b1' in out,out
    assert 'PART_SKIPPED' not in out,out
    resolution=(loader/'mod-runtime/target-resolution.tsv').read_text()
    assert 'parts\ttick\twindows-6.1.4\tMAPPED' in resolution and 'parts\ttick-62\twindows-6.2-b1\tEXACT' in resolution,resolution
    bindings=(loader/'mod-runtime/mod-bindings.properties').read_text()
    assert 'part.provides.Ops=PartOps' in bindings and 'mod.parts.part.bitwig-6.2=loaded' in bindings,bindings
    lines=execute(base,loader,bin)
    assert lines==['always:6.2 part','new:neu:calls=1','tick'],lines
    print('PASS 1: on 6.2-b1 both parts load (main MAPPED, 6.2 part EXACT), Bml.part finds the 6.2 part, common state is shared')

    out,rc,(base,loader,bin)=prepare(T,'v6110','6.1.10',False,manifest())
    assert rc==0 and 'PREPARE_OK' in out,out
    assert 'PART_SKIPPED_FOR_VERSION parts#bitwig-6.2: for Bitwig from 6.2, not 6.1.10' in out,out
    assert execute(base,loader,bin)==['always:no part','old','tick']
    print('PASS 2: on 6.1.10 only the main part loads')

    out,rc,_=prepare(T,'rel62','6.2',True,manifest(),sources=('windows-6.1.4','windows-6.2-b1'))
    assert rc!=0 and "isn't available on Bitwig 6.2" in out and 'its 6.2 part is made for Bitwig 6.2-b1' in out,out
    print('PASS 3: a part the map can\'t translate makes the mod unavailable, naming the part')

    out,rc,_=prepare(T,'gap','6.1.10',False,manifest(main_range={'from':'6.2'}))
    assert rc!=0 and 'it has no part for Bitwig 6.1.10' in out,out
    print('PASS 4: no part for the version: not available, in words')

    out,rc,_=prepare(T,'newer','6.1.10',False,manifest(loader_min='9.0.0'))
    assert rc!=0 and 'Needs Patchbay 9.0.0 or later; this is Patchbay ' in out,out
    # requires "patchbay" (what older loaders refuse in words): this loader reads it as a minimum loader version
    out,rc,_=prepare(T,'reqold','6.1.10',False,{**manifest(),'requires':[{'id':'patchbay','min_version':'0.37.0-dev.1'}]})
    assert rc==0 and 'PREPARE_OK' in out,out
    out,rc,_=prepare(T,'reqnew','6.1.10',False,{**manifest(),'requires':[{'id':'patchbay','min_version':'9.0.0'}]})
    assert rc!=0 and 'Needs Patchbay 9.0.0 or later; this is Patchbay ' in out,out
    out,rc,_=prepare(T,'badrange','6.1.10',False,manifest(part_range={'from':'6.2-beta'}))
    assert rc!=0 and '"6.2-beta" isn\'t a Bitwig version like 6.1, 6.0.11 or 6.2-b1' in out,out
    out,rc,_=prepare(T,'outside','6.1.10',False,manifest(part_built='6.1.4'))
    assert rc!=0 and "built against Bitwig 6.1.4, which isn't in its range (from 6.2)" in out,out
    print('PASS 5: a newer loader needed, an unreadable version and a part built outside its range are refused in words')
    print('PARTS_OK')
finally:
    shutil.rmtree(T,ignore_errors=True)

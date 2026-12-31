#!/usr/bin/env python3
"""@ForVersions (a hook's "bitwig_versions"): a hook for other Bitwig versions is left out, the rest of the mod loads.

A synthetic mod built against windows-6.1.4 has:
  always     ENTRY on Foo.tick, every version
  old-greet  ENTRY on Foo.tick, before 6.1     \\ alternatives: exactly one applies
  new-greet  ENTRY on Foo.tick, from 6.1       /
  shader     WRAP_RETURN on Shader.source, from 6.1 (a class "Bitwig 6.0" doesn't have)
and a uses.tsv whose Shader row is marked "from=6.1".

  1. On "Bitwig 6.0" (no Shader in the jar or the remap) it prepares: new-greet and shader are reported as
     HOOK_SKIPPED_FOR_VERSION, and the patched classes run always, old, then Bitwig's own tick.
  2. On "Bitwig 6.1.10" it prepares with new-greet and shader applied: always, new, tick; Shader.source wrapped.
  3. A hook that should apply but can't be translated is still a failure: shader marked from 6.0 (so it
     applies on 6.0) makes the mod not available on 6.0, as before; so does an unmarked uses.tsv row.
  4. A malformed range is refused in words.

Run from a release folder: python loader/tests/smoke_for_versions.py (JDK 21+ on PATH). Temporary installs with
config/portable only. Prints FOR_VERSIONS_OK.
"""
from pathlib import Path
import json,os,shutil,subprocess,tempfile
from smoke_java_preparer import ENV,install,bitwig,builds,remap

def run(*args,ok=True,env=None):
    p=subprocess.run([str(a) for a in args],stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True,env=env)
    if ok and p.returncode:raise AssertionError(f"Command {args} failed {p.returncode}:\n{p.stdout}")
    return p

def write(path,text):
    path.parent.mkdir(parents=True,exist_ok=True);path.write_text(text);return path

def manifest(shader_range={'from':'6.1'},extra_uses=''):
    hook=lambda i,target,transform,method,desc,r=None,args=():{**{'id':i,'transform':transform,'target':target,
        'bridge':{'method':method,'descriptor':desc,'args':list(args)}},**({'bitwig_versions':r} if r else {})}
    return {'manifest_version':2,'mod':{'id':'versions','name':'Versions','version':'1.0','author':'Test','description':'Synthetic @ForVersions test'},
        'built_against':{'bitwig_version':'6.1.4','platform':'windows','architecture':'x64'},
        'helper':{'jar':'helper.jar','class':'Bridge'},
        'targets':{'tick':{'kind':'method','owner':'Foo','name':'tick','descriptor':'()V'},
                   'source':{'kind':'method','owner':'Shader','name':'source','descriptor':'(Ljava/lang/String;)Ljava/lang/String;'}},
        'hooks':[hook('always','tick','INSERT_AT_ENTRY','always','()V'),
                 hook('old-greet','tick','INSERT_AT_ENTRY','old','()V',{'before':'6.1'}),
                 hook('new-greet','tick','INSERT_AT_ENTRY','neu','()V',{'from':'6.1'}),
                 hook('shader','source','WRAP_OBJECT_RETURN','wrap','(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;',shader_range,['arg0'])],
        'trace_targets':[]}

def prepare(tmp,name,version,has_shader,man,uses):
    """A temporary install for runtime windows-<version>; returns (prepare output, return code, install paths)."""
    base=tmp/name;base.mkdir()
    root,loader,mods=install(base);bin=bitwig(base)
    jar=base/'jar'
    write(jar/'Foo.java','public class Foo { public void tick() { System.out.println("tick"); } }')
    if has_shader:write(jar/'Shader.java','public class Shader { public static String source(String name) { return "src:"+name; } }')
    run('javac','--release','21','-d',base/'jarclasses',*jar.glob('*.java'))
    run('jar','cf',bin/'bitwig.jar','-C',base/'jarclasses','.')
    builds(loader,bin/'bitwig.jar','windows-'+version,others=['windows-6.1.4'])
    rows=[('C','Foo','Foo'),('M','Foo','tick','()V','Foo','tick','()V'),('M','Foo','<init>','()V','Foo','<init>','()V')]
    if has_shader:rows+=[('C','Shader','Shader'),('M','Shader','source','(Ljava/lang/String;)Ljava/lang/String;','Shader','source','(Ljava/lang/String;)Ljava/lang/String;')]
    remap(loader,rows,source='windows-6.1.4',target='windows-'+version)
    mod=mods/'versions';mod.mkdir()
    shutil.copy(tmp/'helper.jar',mod/'helper.jar')
    (mod/'mod.json').write_text(json.dumps(man))
    (mod/'uses.tsv').write_text(uses)
    p=run('java','-cp',loader/'app/patchbay.jar','patchbay.loader.JavaPreparer','--loader-root',loader,'--bitwig-bin',bin,'--mods-root',mods,
          ok=False,env={**ENV,'PATCHBAY_PREPARE_FRESH':'1'})
    return p.stdout,p.returncode,(base,loader,bin)

def execute(base,loader,bin,has_shader):
    rt=loader/'mod-runtime'
    main='public class Main { public static void main(String[] a) { new Foo().tick();'+(' System.out.println(Shader.source("TunerDisplayShader"));' if has_shader else '')+' } }'
    write(base/'driver-src/Main.java',main)
    run('javac','-cp',bin/'bitwig.jar','-d',base/'driver',base/'driver-src/Main.java')
    cp=os.pathsep.join(map(str,[rt/'deep-verify-replacements.jar',rt/'helper.jar',bin/'bitwig.jar',base/'driver']))
    return run('java','-Xverify:all','-cp',cp,'Main').stdout.splitlines()

USES='C\tFoo\nC\tShader\tfrom=6.1\nM\tFoo\ttick\t()V\tFoo\nM\tShader\tsource\t(Ljava/lang/String;)Ljava/lang/String;\tShader\tfrom=6.1\n'

T=Path(tempfile.mkdtemp(prefix='bml-for-versions-'))
try:
    write(T/'h/Bridge.java','public class Bridge {'
        ' public static void always() { System.out.println("always"); }'
        ' public static void old() { System.out.println("old"); }'
        ' public static void neu() { System.out.println("new"); }'
        ' public static String wrap(String source, String name) { return source+"+modded("+name+")"; } }')
    run('javac','--release','21','-d',T/'hc',T/'h/Bridge.java')
    run('jar','cf',T/'helper.jar','-C',T/'hc','.')

    out,rc,(base,loader,bin)=prepare(T,'v60','6.0',False,manifest(),USES)
    assert rc==0 and 'PREPARE_OK' in out,out
    assert 'HOOK_SKIPPED_FOR_VERSION versions::new-greet: for Bitwig from 6.1, not 6.0' in out,out
    assert 'HOOK_SKIPPED_FOR_VERSION versions::shader: for Bitwig from 6.1, not 6.0' in out,out
    assert 'unmapped declared target' not in out,out
    report=(loader/'mod-runtime/transform-report.txt').read_text()
    assert 'HOOK_SKIPPED_FOR_VERSION\tversions::shader\tfor Bitwig from 6.1\tinstalled 6.0' in report,report
    resolution=(loader/'mod-runtime/target-resolution.tsv').read_text()
    assert 'versions\tsource\twindows-6.1.4\tSKIPPED_FOR_VERSION' in resolution and 'UNMAPPED' not in resolution,resolution
    assert execute(base,loader,bin,False)==['always','old','tick']
    print('PASS 1: on 6.0 the 6.1+ hooks are left out, the alternative for 6.0 applies, the class runs')

    out,rc,(base,loader,bin)=prepare(T,'v6110','6.1.10',True,manifest(),USES)
    assert rc==0 and 'PREPARE_OK' in out and 'HOOK_SKIPPED_FOR_VERSION versions::old-greet' in out,out
    assert 'versions::shader' not in out.split('PREPARE_OK')[0].replace('HOOK_SKIPPED_FOR_VERSION versions::old-greet',''),out
    assert execute(base,loader,bin,True)==['always','new','tick','src:TunerDisplayShader+modded(TunerDisplayShader)']
    print('PASS 2: on 6.1.10 the 6.1+ hooks apply, the 6.0 alternative is left out')

    out,rc,_=prepare(T,'v60-wrong','6.0',False,manifest({'from':'6.0'}),USES)
    assert rc!=0 and "isn't available on Bitwig 6.0" in out and 'Shader.source' in out,out
    out,rc,_=prepare(T,'v60-unmarked','6.0',False,manifest(),USES.replace('C\tShader\tfrom=6.1','C\tShader'))
    assert rc!=0 and "isn't available on Bitwig 6.0" in out and 'Shader' in out,out
    print('PASS 3: a hook or name that should apply on 6.0 but can\'t be translated still makes the mod unavailable')

    out,rc,_=prepare(T,'v60-bad','6.0',False,manifest({'from':'6.1','before':'6.0'}),USES)
    assert rc!=0 and 'bitwig_versions from 6.1 before 6.0 includes no version' in out,out
    out,rc,_=prepare(T,'v60-bad2','6.0',False,manifest({'since':'6.1'}),USES)
    assert rc!=0 and 'takes "from" and "before" only' in out,out
    print('PASS 4: malformed ranges are refused in words')
    print('FOR_VERSIONS_OK')
finally:
    shutil.rmtree(T,ignore_errors=True)

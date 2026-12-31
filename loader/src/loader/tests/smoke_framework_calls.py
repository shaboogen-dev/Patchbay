#!/usr/bin/env python3
"""A ticked mod calling a framework member the installed framework doesn't have (FRAMEWORK_MEMBER_MISSING), and
the tick a newly found mod starts with, through the command line on a synthetic install (as smoke_command_line.py:
a stand-in Bitwig, a synthetic map pack, config/portable). A framework's API is compiled with a method, a field and
a class that its installed jar no longer has; mods compiled against it call them. Never starts Bitwig. Run from a
release folder (loader/tests/), with JDK 21+ and Python 3."""
import tempfile
from pathlib import Path
from smoke_java_preparer import command,dump
from smoke_command_line import Install,fake_bitwig,map_pack,mod,by_id,codes

def jar(out,classes):
    out.parent.mkdir(parents=True,exist_ok=True)
    command(['jar','cf',out,'-C',classes,'.'])

def java(folder,files):
    """Writes {relative path: source} under folder/src and compiles it to folder/classes."""
    src=folder/'src';cls=folder/'classes'
    paths=[]
    for rel,text in files.items():
        p=src/rel;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(text,encoding='utf-8');paths.append(p)
    return src,cls,paths

def run():
    with tempfile.TemporaryDirectory(prefix='patchbay-fwcalls-') as d:
        base=Path(d)
        inst=Install(base)
        bw=base/'bw/com/example';bw.mkdir(parents=True);bwc=base/'bwc'
        (bw/'Foo.java').write_text('package com.example; public class Foo { public void tick() {} }')
        command(['javac','-d',bwc,bw/'Foo.java'])
        exe,bjar=fake_bitwig(base,'Bitwig Studio (stand-in)',bwc)
        map_pack(inst.root/'maps/smoke-map','smoke-map','1.0.0',bjar)
        inst.set_props(bitwig_executable=str(exe))
        mods=inst.root/'mods'

        # The framework's API as mods were compiled against it (old), and as installed (new: gone() and LIMIT and Removed are gone).
        old={'bml/fwsmoke/Api.java':'package bml.fwsmoke; public class Api extends java.util.ArrayList<String> {'
                 ' public static int LIMIT=3; public static void kept(String s) {} public static void gone(String s) {} }',
             'bml/fwsmoke/Removed.java':'package bml.fwsmoke; public class Removed { public static void call() {} }',
             'bml/fwsmoke/Base.java':'package bml.fwsmoke; public class Base { public void inherited() {} }',
             'bml/fwsmoke/Child.java':'package bml.fwsmoke; public class Child extends Base {}'}
        new={'bml/fwsmoke/Api.java':'package bml.fwsmoke; public class Api extends java.util.ArrayList<String> { public static void kept(String s) {} }',
             'bml/fwsmoke/Base.java':old['bml/fwsmoke/Base.java'],'bml/fwsmoke/Child.java':old['bml/fwsmoke/Child.java']}
        _,oldc,paths=java(base/'api-old',old);command(['javac','-d',oldc,*paths])
        _,newc,paths=java(base/'api-new',new);command(['javac','-d',newc,*paths])
        fw=mod(mods,'fwsmoke','Framework: Smoke',helper={'jar':'helper.jar'});jar(fw/'helper.jar',newc)

        def caller(mid,name,body):
            _,cls,paths=java(base/mid,{f'smoke/{mid}/Main.java':f'package smoke.{mid}; public class Main {{ public static void run(bml.fwsmoke.Api a) {{ {body} }} }}'})
            command(['javac','-cp',oldc,'-d',cls,*paths])
            d=mod(mods,mid,name,helper={'jar':'helper.jar'},requires=[{'id':'fwsmoke'}]);jar(d/'helper.jar',cls)
        caller('good','Smoke: Good','bml.fwsmoke.Api.kept("x"); a.size(); a.add("y"); new bml.fwsmoke.Child().inherited(); a.hashCode();')
        caller('stale','Smoke: Stale','bml.fwsmoke.Api.kept("x"); bml.fwsmoke.Api.gone("x"); int n=bml.fwsmoke.Api.LIMIT;')
        caller('gone','Smoke: Gone Class','bml.fwsmoke.Removed.call();')

        # Newly found mods that can load start ticked; none has a saved tick yet.
        rc,o,_=inst.run('mods','list');assert rc==0,o
        m=by_id(o)
        assert all(m[i]['ticked'] for i in ('fwsmoke','good','stale','gone')),m
        print('PASS: newly found mods that can load start ticked')
        assert not any(i['code']=='FRAMEWORK_MEMBER_MISSING' for i in m['good']['issues']),m['good']['issues']
        stale=[i for i in m['stale']['issues'] if i['code']=='FRAMEWORK_MEMBER_MISSING']
        assert len(stale)==1 and stale[0]['severity']=='blocking',m['stale']['issues']
        msg=stale[0]['message']
        assert msg.startswith('Smoke: Stale calls ') and 'Api.gone(String)' in msg and 'Api.LIMIT' in msg and 'Framework: Smoke 1.0.0' in msg,msg
        assert 'Api.kept' not in msg,msg
        gone=[i for i in m['gone']['issues'] if i['code']=='FRAMEWORK_MEMBER_MISSING']
        assert len(gone)==1 and 'bml.fwsmoke.Removed' in gone[0]['message'],m['gone']['issues']
        assert o['load_blocked'] is True,o
        print('PASS: a removed method, field and class are blocking FRAMEWORK_MEMBER_MISSING entries naming the mod and the call;'
              ' inherited (mod and Java) members and kept ones are not')
        rc,o,_=inst.run('prepare','--check')
        assert rc==1 and o['error']['code']=='FRAMEWORK_MEMBER_MISSING' and 'FRAMEWORK_MEMBER_MISSING' in codes(o['errors']),o
        print('PASS: prepare --check refuses with FRAMEWORK_MEMBER_MISSING (exit 1)')
        rc,o,_=inst.run('mods','untick','stale','gone');assert rc==0,o
        rc,o,_=inst.run('mods','list');assert rc==0 and o['load_blocked'] is False,o
        assert not any(i['code']=='FRAMEWORK_MEMBER_MISSING' for x in o['mods'] for i in x['issues']),o
        print('PASS: unticking the mods clears the entries and unblocks Load')
        # A mod found later still starts ticked; one saved unticked stays unticked.
        caller('later','Smoke: Later','bml.fwsmoke.Api.kept("x");')
        rc,o,_=inst.run('mods','list');m=by_id(o)
        assert m['later']['ticked'] and not m['stale']['ticked'],m
        print('PASS: a mod found later starts ticked; saved ticks stay')

if __name__=='__main__':
    run()
    print('FRAMEWORK_CALLS_SMOKE_OK')

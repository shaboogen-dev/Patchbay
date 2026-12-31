#!/usr/bin/env python3
"""Synthetic 6.1.3-built manifest translated onto a synthetic 6.1.4 jar through a remap (the way a map pack maps it).
Runs JavaPreparer on a temporary install with config/portable; run from a release folder (loader/tests/)."""
from pathlib import Path
import json,tempfile
from smoke_java_preparer import command,install,bitwig,builds,remap
with tempfile.TemporaryDirectory(prefix='bml-614-compat-') as root:
    root=Path(root); bml,loader,mods=install(root)
    jarbin=bitwig(root)
    src=root/'src'/'com'/'example';src.mkdir(parents=True)
    (src/'Foo614.java').write_text('package com.example; public class Foo614 { public void tick614() { System.out.println("OK_614"); } }')
    classes=root/'classes';command(['javac','-d',classes,src/'Foo614.java']);command(['jar','cf',jarbin/'bitwig.jar','-C',classes,'.'])
    builds(loader,jarbin/'bitwig.jar','windows-6.1.4',others=['windows-6.1.3'])
    remap(loader,[('C','com/example/Foo','com/example/Foo614'),('M','com/example/Foo','tick','()V','com/example/Foo614','tick614','()V')])
    m=mods/'portable';m.mkdir()
    manifest={'manifest_version':2,'mod':{'id':'portable','name':'Portable test','version':'0.1.0','author':'test','description':'Synthetic fixture'},'built_against':{'bitwig_version':'6.1.3','platform':'windows','architecture':'x64'},'targets':{'core.method':{'kind':'method','owner':'com/example/Foo','name':'tick','descriptor':'()V'}},'hooks':[],'trace_targets':[{'id':'trace','target':'core.method'}]}
    (m/'mod.json').write_text(json.dumps(manifest))
    cmd=['java','-cp',loader/'app'/'patchbay.jar','patchbay.loader.JavaPreparer','--loader-root',loader,'--bitwig-bin',jarbin,'--mods-root',mods]
    got=command(cmd); assert 'PREPARE_OK' in got.stdout,got.stdout
    rows=(loader/'mod-runtime/target-resolution.tsv').read_text()
    assert 'MAPPED' in rows and 'Foo614.tick614()V' in rows,rows
    print('PASS: synthetic 6.1.3 mod physically translated onto recognized 6.1.4 runtime')
    # Future/ancillary declarations can be absent without causing
    # a mod with fully translated hooks and diagnostic targets to fail preparation.
    manifest['targets']['ancillary.unmapped']={'kind':'method','owner':'com/example/Foo','name':'unmappedOptional','descriptor':'()V'}
    (m/'mod.json').write_text(json.dumps(manifest))
    got=command(cmd)
    rows=(loader/'mod-runtime/target-resolution.tsv').read_text()
    props=(loader/'mod-runtime/mod-bindings.properties').read_text()
    assert 'ancillary.unmapped\twindows-6.1.3\tUNMAPPED\tmethod' in rows,rows
    assert 'mod.portable.target.ancillary.unmapped.status=UNMAPPED' in props,props
    assert 'mod.portable.target.ancillary.unmapped.owner=' not in props,props
    print('PASS: unmapped unused declaration is audited, without leaking stale JVM owner into runtime bindings')
    manifest['trace_targets'].append({'id':'optional-unmapped','target':'ancillary.unmapped','optional':True})
    (m/'mod.json').write_text(json.dumps(manifest))
    got=command(cmd)
    assert 'PREPARE_OK' in got.stdout and 'OPTIONAL_TRACE_UNMAPPED: portable/optional-unmapped' in got.stdout,got.stdout
    assert 'optional-unmapped' not in (loader/'mod-runtime/targets.tsv').read_text()
    print('PASS: an optional trace on an unmapped declaration is left out')
    manifest['trace_targets'][-1].pop('optional')
    (m/'mod.json').write_text(json.dumps(manifest))
    fail=command(cmd,ok=False)
    assert fail.returncode!=0 and 'Cannot translate required target' in fail.stdout,fail.stdout
    print('PASS: referencing an unmapped declaration in a trace fails closed')
    manifest['trace_targets'].pop()
    manifest['targets'].pop('ancillary.unmapped')
    manifest['targets']['core.method']['name']='nonexistent';(m/'mod.json').write_text(json.dumps(manifest))
    fail=command(cmd,ok=False)
    assert fail.returncode!=0 and 'Cannot translate required target' in fail.stdout,fail.stdout
    print('PASS: unknown cross-version source target fails instead of silently falling back')

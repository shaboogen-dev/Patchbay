#!/usr/bin/env python3
"""Synthetic Manifest v3.1 binding and isolation smoke; never starts Bitwig."""
import hashlib,json,os,shutil,subprocess,tempfile
from pathlib import Path
from smoke_java_preparer import command,dump,install,bitwig,builds

def run():
 with tempfile.TemporaryDirectory(prefix='bml-debug-outputs-') as t:
  base=Path(t);root,loader,mods=install(base);state=root/'state'
  state.mkdir(); (root/'components').mkdir()
  bbin=bitwig(base)
  src=base/'src/com/example';src.mkdir(parents=True);classes=base/'classes'
  (src/'Foo.java').write_text('package com.example; public class Foo {public void tick(){}}')
  command(['javac','-d',classes,src/'Foo.java']);command(['jar','cf',bbin/'bitwig.jar','-C',classes,'.'])
  builds(loader,bbin/'bitwig.jar')
  for name,version in [('alpha',3),('legacy',2)]:
   folder=mods/name;folder.mkdir()
   manifest={'manifest_version':version,'mod':{'id':name,'name':name,'version':'1.0','author':'Test','description':'Synthetic'},'built_against':{'bitwig_version':'6.1.3','platform':'windows','architecture':'x64'},'targets':{},'hooks':[],'trace_targets':[{'id':'trace','class':'com.example.Foo','method':'tick','descriptor':'()V'}]}
   if version==3:
    manifest['package_type']='mod';manifest['diagnostics']={'outputs':{'runtime':{'kind':'file','path':'runtime.log'},'events':{'kind':'directory','path':'events'}}}
   dump(folder/'mod.json',manifest)
  cmd=['java','-cp',loader/'app/patchbay.jar','patchbay.loader.JavaPreparer','--loader-root',loader,'--bitwig-bin',bbin,'--mods-root',mods]
  session=(root/'sessions'/'2026-10-11_12-30-00_abcd1234abcd');session.mkdir(parents=True)
  debug={'PATCHBAY_TRACE_ENABLED':'1','PATCHBAY_SESSION_ID':session.name,'PATCHBAY_SESSION_ROOT':str(session)}
  run=command(cmd,debug);assert 'PREPARE_OK' in run.stdout,run.stdout
  props=(loader/'mod-runtime/mod-bindings.properties').read_text()
  assert 'mod.alpha.diagnostics.enabled=true' in props
  assert 'mod.alpha.diagnostics.output.runtime.path=' in props
  assert 'mod.alpha.diagnostics.output.events.kind=directory' in props
  assert 'mod.legacy.diagnostics.root.path=' in props
  assert 'mod-logs/mod-alpha' in props.replace('\\','/') and 'mod-logs/mod-legacy' in props.replace('\\','/')
  assert (session/'mod-logs/mod-alpha').is_dir() and (session/'mod-logs/mod-legacy').is_dir()
  assert not (session/'mod-logs/mod-alpha/runtime.log').exists(), 'optional file should not be created by Patchbay'
  print('PASS: debug bindings are early and isolated per mod, optional outputs are not created')
  run=command(cmd,{'PATCHBAY_TRACE_ENABLED':'0','PATCHBAY_SESSION_ID':session.name,'PATCHBAY_SESSION_ROOT':str(session)})
  props=(loader/'mod-runtime/mod-bindings.properties').read_text()
  assert 'diagnostics.' not in props,props
  print('PASS: normal mode retains v2/v3 preparation without optional debug bindings')
  bad=json.loads((mods/'alpha/mod.json').read_text());bad['diagnostics']['outputs']['runtime']['path']='../unsafe.log';dump(mods/'alpha/mod.json',bad)
  badRun=command(cmd,debug,False)
  assert badRun.returncode!=0 and 'unsafe' in badRun.stdout.lower(),badRun.stdout
  print('PASS: selected unsafe v3 diagnostics block preparation')
  selection=state/'enable.txt';selection.write_text('legacy\n')
  run=command(cmd,{**debug,'PATCHBAY_MOD_SELECTION_ACTIVE':'1','PATCHBAY_ENABLED_MODS_FILE':str(selection)})
  assert 'PREPARE_OK' in run.stdout,run.stdout
  print('PASS: invalid unselected v3 diagnostics do not contaminate v2 prepare')
  # The v3 schema describes mods only (components/ is passed through, not validated).
  v3=json.loads((loader/'mod-v3.schema.json').read_text())
  assert 'diagnostics' in v3['properties'] and 'oneOf' not in v3 and 'component_groups' not in v3['properties']
  print('DIAGNOSTICS_V31_SYNTHETIC_OK')
if __name__=='__main__':run()

#!/usr/bin/env python3
"""Synthetic mixed v2/v3 Java preparation. Never modifies an installed Bitwig."""
import json,tempfile
from pathlib import Path
from smoke_java_preparer import command,dump,install,bitwig,builds

def fixture(name):
 return {'id':name,'name':name,'version':'1.0','author':'Test','description':'Fixture'}

def run():
 with tempfile.TemporaryDirectory(prefix='bml-v3-prep-') as d:
  root,loader,mods=install(Path(d));children=root/'components';state=root/'state'
  children.mkdir();state.mkdir()
  bbin=bitwig(Path(d))
  src=Path(d)/'src/com/example';src.mkdir(parents=True);classes=Path(d)/'classes'
  (src/'Foo.java').write_text('package com.example; public class Foo { public void tick() {} }')
  command(['javac','-d',classes,src/'Foo.java']);command(['jar','cf',bbin/'bitwig.jar','-C',classes,'.'])
  builds(loader,bbin/'bitwig.jar')
  base={'built_against':{'bitwig_version':'6.1.3','platform':'windows','architecture':'x64'},'targets':{},'hooks':[],'trace_targets':[{'id':'trace','class':'com.example.Foo','method':'tick','descriptor':'()V'}]}
  legacy=mods/'legacy';legacy.mkdir();dump(legacy/'mod.json',{'manifest_version':2,'mod':fixture('legacy'),**base})
  # A v3 mod that still declares component groups: Patchbay ignores them.
  parent=mods/'parent';parent.mkdir()
  dump(parent/'mod.json',{'manifest_version':3,'package_type':'mod','mod':fixture('parent'),**base,
   'component_groups':{'themes':{'name':'Themes','selection':'single','required_resources':{'theme':{'kind':'file'}}}}})
  # components/ holds anything: a component manifest naming a group nobody declares, loose files, broken JSON.
  c=children/'dark';c.mkdir()
  dump(c/'mod.json',{'manifest_version':3,'package_type':'component','component':{**fixture('dark'),'parent':'parent','group':'nothing'},'resources':{'theme':{'kind':'file','path':'theme.bte'}}})
  (c/'theme.bte').write_text('dark')
  (children/'loose.bte').write_text('x');(children/'broken.json').write_text('{ not json')
  # A choice saved before 1.0 is ignored and deleted: components aren't chosen in Patchbay.
  choices=state/'selected-components.properties';choices.write_text('component.parent.group.themes.ids=dark\n')
  selected=state/'mods.txt';selected.write_text('parent\nlegacy\n')
  cmd=['java','-cp',loader/'app/patchbay.jar','patchbay.loader.JavaPreparer','--loader-root',loader,'--bitwig-bin',bbin,'--mods-root',mods]
  env={'PATCHBAY_MOD_SELECTION_ACTIVE':'1','PATCHBAY_ENABLED_MODS_FILE':str(selected)}
  run=command(cmd,env)
  binding=(loader/'mod-runtime/mod-bindings.properties').read_text()
  assert 'PREPARE_OK' in run.stdout and 'mods=2' in run.stdout,run.stdout
  assert 'loader.components.path=' in binding and str(children.resolve()).replace('\\','/').split(':')[-1] in binding,binding
  assert not any(l.startswith('component.') for l in binding.splitlines()),'no component group bindings'
  assert 'theme.bte' not in (loader/'mod-runtime/resource-resolution.tsv').read_text()
  assert not choices.exists(),'the old choice file is deleted'
  print('PASS: mixed v2/v3 prepare; components/ passed through by its path only; component_groups and component manifests ignored; an old choice file deleted')
  (c/'theme.bte').unlink();(children/'new.json').write_text('{}')
  run=command(cmd,env);assert 'PREPARE_OK' in run.stdout,run.stdout
  assert not any(l.startswith('component.') for l in (loader/'mod-runtime/mod-bindings.properties').read_text().splitlines())
  print('PASS: a changed components/ still prepares, and still binds nothing but its path')
  selected.write_text('legacy\n')
  run=command(cmd,env);assert 'mods=1' in run.stdout,run.stdout
  print('PASS: the selection still decides what prepares')
  print('MANIFEST_V3_PREPARER_OK')

if __name__=='__main__':run()

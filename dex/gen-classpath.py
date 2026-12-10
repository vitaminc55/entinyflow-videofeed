#!/usr/bin/env python3
"""Regenerate classpath.txt: entinyFlow app classes + Android SDK + gradle deps.

Requires a built entinyFlow worktree (gradle assembleDebug outputs) and the
same gradle cache the app was built with. Paths are Windows-style.
"""
import os
import glob

ENTINY = 'D:/VibeCoding/entinyFlow/entinyFlow'
WT = ENTINY + '/worktree'
SDK = 'D:/Android/Sdk'
M2 = 'C:/Users/Hpc/.gradle/caches/modules-2/files-2.1'
GRADLE_VER = '9.9.2'

entries = []
entries.append(f'{SDK}/platforms/android-36/android.jar')
entries.append(f'{WT}/TMessagesProj_App/build/intermediates/compile_and_runtime_r_class_jar/debug/processDebugResources/R.jar')

for art in ['kotlin-stdlib/2.2.10', 'kotlin-stdlib-jdk8/2.2.10', 'kotlin-stdlib-jdk7/2.2.10']:
    for j in glob.glob(M2 + '/org.jetbrains.kotlin/' + art + '/**/*.jar', recursive=True):
        if 'sources' not in j and 'javadoc' not in j:
            entries.append(j.replace(os.sep, '/'))

for root, _dirs, files in os.walk(WT):
    r = root.replace(os.sep, '/')
    if '/build/' not in r and 'buildout' not in r:
        continue
    if r.endswith('/classes') or r.endswith('bundleLibRuntimeToDirDebug'):
        entries.append(r)
    if 'compile_library_classes_jar' in r:
        for f in files:
            if f == 'classes.jar':
                entries.append(r + '/classes.jar')

for j in glob.glob(f'C:/Users/Hpc/.gradle/caches/{GRADLE_VER}/transforms/*/transformed/*/jars/classes.jar'):
    entries.append(j.replace(os.sep, '/'))

for j in glob.glob(M2 + '/**/*.jar', recursive=True):
    if 'sources' in j or 'javadoc' in j:
        continue
    p = j.replace(os.sep, '/')
    if '/org.jetbrains.kotlin/' in p:
        last = p.rsplit('/', 1)[-1]
        if '/2.2.10/' not in p or ('kotlin-stdlib' not in last and 'stdlib-jdk' not in p):
            continue
    if p not in entries:
        entries.append(p)

seen = set()
out = []
for e in entries:
    if e not in seen:
        seen.add(e)
        out.append(e)

with open('classpath.txt', 'w') as f:
    f.write(';'.join(out))
print(f'{len(out)} classpath entries')

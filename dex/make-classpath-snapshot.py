#!/usr/bin/env python3
"""Build classpath-snapshot.jar: a single jar merging every classpath entry
needed to compile feed.dex, for use on machines without an entinyFlow checkout.

Usage (on a machine with a built entinyFlow worktree):
    python gen-classpath.py            # produces classpath.txt
    python make-classpath-snapshot.py  # produces classpath-snapshot.jar

The snapshot jar is published as a GitHub release asset; CI downloads it.
kotlin-stdlib jars are NOT merged (the compiler needs them as distinct
entries) - fetch them from Maven Central instead.
"""
import os
import sys
import zipfile

HERE = os.path.dirname(os.path.abspath(__file__))
SRC = os.path.join(HERE, 'classpath.txt')
OUT = os.path.join(HERE, 'classpath-snapshot.jar')


def keep(entry: str) -> bool:
    e = entry.replace('\\', '/')
    if 'platforms/android-36/android.jar' in e:
        return True
    if e.endswith('compile_and_runtime_r_class_jar/debug/processDebugResources/R.jar'):
        return True
    if '/worktree/' in e:
        # runtime/transformed dirs duplicate the transforms jars - skip them
        return not (
            'runtime_library_classes_dir' in e
            or 'bundleLibRuntimeToDirDebug' in e
            or '/.transforms/' in e
        )
    if 'transforms' in e:
        return e.endswith('classes.jar')
    if 'modules-2' in e:
        return (
            'kotlin-stdlib/2.2.10' in e
            or 'kotlin-stdlib-jdk8/2.2.10' in e
            or 'kotlin-stdlib-jdk7/2.2.10' in e
            or 'annotations/23.0.0' in e
            or 'annotations/13.0' in e
            or 'lifecycle-common-jvm/2.8.0' in e
        )
    return False


def main() -> None:
    entries = [e.strip() for e in open(SRC).read().split(';') if e.strip()]
    entries = [e for e in entries if keep(e)]
    seen = set()
    count = 0
    with zipfile.ZipFile(OUT, 'w', zipfile.ZIP_DEFLATED, compresslevel=6) as z:
        for e in entries:
            p = e.replace('/', os.sep)
            if os.path.isdir(p):
                for root, _dirs, files in os.walk(p):
                    for f in files:
                        if not (f.endswith('.class') or f.endswith('.kotlin_module')):
                            continue
                        fp = os.path.join(root, f)
                        arc = os.path.relpath(fp, p).replace(os.sep, '/')
                        if arc in seen:
                            continue
                        seen.add(arc)
                        z.write(fp, arc)
                        count += 1
            elif os.path.isfile(p) and p.lower().endswith('.jar'):
                try:
                    with zipfile.ZipFile(p) as src:
                        for info in src.infolist():
                            arc = info.filename
                            if not (arc.endswith('.class') or arc.endswith('.kotlin_module')):
                                continue
                            if arc in seen:
                                continue
                            seen.add(arc)
                            z.writestr(info, src.read(info.filename))
                            count += 1
                except Exception as exc:
                    print('skip bad jar', p, exc, file=sys.stderr)
    print(f'{count} classes -> {OUT} ({os.path.getsize(OUT) / 1e6:.1f} MB)')


if __name__ == '__main__':
    main()

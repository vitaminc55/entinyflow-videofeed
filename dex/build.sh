#!/bin/bash
# build feed.dex from Kotlin sources against the entinyFlow app classpath
set -e
cd "$(dirname "$0")"

if [ ! -f classpath.txt ]; then
  python gen-classpath.py
fi

M2='C:\Users\Hpc\.gradle\caches\modules-2\files-2.1'
KOTLINC_JAR="$M2\org.jetbrains.kotlin\kotlin-compiler-embeddable\2.2.10\6882d39ef03b18879c1a5d2a83c2212361bed5fe\kotlin-compiler-embeddable-2.2.10.jar"
STDLIB="$M2\org.jetbrains.kotlin\kotlin-stdlib\2.2.10\30de6faa127a4a012db8e71bf1b9c0a99b1402b2\kotlin-stdlib-2.2.10.jar"
REFLECT=$(find "$M2/org.jetbrains.kotlin/kotlin-reflect/2.2.10" -name '*.jar' | grep -v sources | head -1 | tr '/' '\\')
SCRIPT_RT=$(find "$M2/org.jetbrains.kotlin/kotlin-script-runtime/2.2.10" -name '*.jar' | grep -v sources | head -1 | tr '/' '\\')
DAEMON=$(find "$M2/org.jetbrains.kotlin/kotlin-daemon-embeddable/2.2.10" -name '*.jar' | grep -v sources | head -1 | tr '/' '\\')
COROUTINES=$(find "$M2/org.jetbrains.kotlinx/kotlinx-coroutines-core-jvm" -name 'kotlinx-coroutines-core-jvm-1.11.0.jar' | head -1 | tr '/' '\\')
ANNOTATIONS=$(find "$M2/org.jetbrains/annotations" -name 'annotations-23.0.0.jar' | head -1 | tr '/' '\\')
COMPILER_CP="$KOTLINC_JAR;$STDLIB;$REFLECT;$SCRIPT_RT;$DAEMON;$COROUTINES;$ANNOTATIONS"

rm -rf build/classes build/javacls && mkdir -p build/classes build/javacls
find src -name '*.kt' | sort > sources.txt

CP=$(cat classpath.txt)
{
  echo "-no-stdlib"
  echo "-no-reflect"
  echo "-jvm-target 11"
  echo "-Xno-param-assertions"
  echo "-Xno-receiver-assertions"
  echo "-Xno-call-assertions"
  echo "-Xno-unified-null-checks"
  echo "-classpath"
  echo "\"$CP;build/javacls\""
  echo "-d"
  echo "build/classes"
  cat sources.txt
} > kotlinc.args

echo "== javac (stdlib shims) =="
python - <<'PYEOF'
cp = open('classpath.txt').read().strip()
with open('javac.args', 'w') as f:
    f.write('-cp\n"%s;D:/Android/Sdk/platforms/android-36/android.jar"\n-d\nbuild/javacls\n' % cp)
    import glob
    for p in glob.glob('src-java/**/*.java', recursive=True):
        f.write('"%s"\n' % p.replace('\\', '/'))
PYEOF
javac --release 8 @javac.args

echo "== kotlinc =="
java -cp "$COMPILER_CP" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler @kotlinc.args

cp -r build/javacls/* build/classes/

echo "== jar =="
cd build/classes && jar cf ../feed-classes.jar . && cd ../..

echo "== d8 =="
mkdir -p build/feed
"/d/Android/Sdk/build-tools/36.0.0/d8.bat" --release --min-api 26 \
  --lib "D:/Android/Sdk/platforms/android-36/android.jar" \
  --output build/feed \
  build/feed-classes.jar vendor/*.dex

mkdir -p ../src/assets
cp build/feed/classes.dex ../src/assets/feed.dex
ls -la ../src/assets/feed.dex

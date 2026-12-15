#!/usr/bin/env bash
# CI variant of build.sh: compiles feed.dex on Linux without an entinyFlow checkout.
# Expects in dex/:
#   classpath-snapshot.jar      (release asset "classpath-base")
#   libs/kotlin-stdlib-2.2.10.jar, kotlin-stdlib-jdk8-2.2.10.jar, kotlin-stdlib-jdk7-2.2.10.jar
#   r8.jar                      (com.android.tools:r8 from dl.google.com)
#   kotlinc on PATH or KOTLINC env pointing at the kotlin-compiler dist bin dir
set -euo pipefail
cd "$(dirname "$0")"

CP="classpath-snapshot.jar"
for j in libs/kotlin-stdlib-*.jar; do
  [ -e "$j" ] && CP="$CP:$j"
done

rm -rf build/classes build/javacls build/feed
mkdir -p build/classes build/javacls build/feed
find src -name '*.kt' | sort > sources.txt
find src-java -name '*.java' | sort > javasources.txt

echo "== javac (stdlib shims) =="
javac --release 8 -cp "$CP" -d build/javacls @javasources.txt

echo "== kotlinc =="
{
  echo "-no-stdlib"
  echo "-no-reflect"
  echo "-jvm-target 11"
  echo "-Xno-param-assertions"
  echo "-Xno-receiver-assertions"
  echo "-Xno-call-assertions"
  echo "-Xno-unified-null-checks"
  echo "-classpath"
  echo "\"$CP:build/javacls\""
  echo "-d"
  echo "build/classes"
  cat sources.txt
} > kotlinc.args

if [ -n "${KOTLINC:-}" ]; then
  "$KOTLINC" @kotlinc.args
else
  kotlinc @kotlinc.args
fi

cp -r build/javacls/* build/classes/

echo "== jar =="
cd build/classes && jar cf ../feed-classes.jar . && cd ../..

echo "== d8 =="
java -cp r8.jar com.android.tools.r8.D8 --release --min-api 26 \
  --lib classpath-snapshot.jar \
  --output build/feed \
  build/feed-classes.jar vendor/*.dex

mkdir -p ../src/assets
cp build/feed/classes.dex ../src/assets/feed.dex
ls -la ../src/assets/feed.dex

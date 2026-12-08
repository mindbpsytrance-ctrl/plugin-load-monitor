#!/bin/sh
# Builds the mod into ./out/plugin-load-monitor (written against Bitwig 6.1.4's class names; Patchbay
# translates them to the Bitwig you run). See "Build from source" in the repository README.
#
# Needed (set these variables if the defaults below are not right):
#   BITWIG_614_JAR, BITWIG_614_LIBS  bitwig.jar and libs.jar of Bitwig Studio 6.1.4 (read, never copied)
#   BML       Patchbay Mod Loader folder (the one that holds modkit/ and mods/)
#   JAVA25    a Java 25 launcher; Bitwig's bundled one works
#   JARS      where the compile jars made from the two jars above are kept (default: build/jars)
set -e
cd "$(dirname "$0")"

MOD=plugin-load-monitor
if [ -z "${BML:-}" ]; then
  for d in "$HOME"/.local/share/PatchbayLauncher/installs/BML-* "$HOME"/BML-*; do
    [ -d "$d/modkit" ] && BML=$d
  done
fi
: "${BML:?set BML to your Patchbay Mod Loader folder}"
: "${BITWIG_614_JAR:?set BITWIG_614_JAR to Bitwig Studio 6.1.4's bitwig.jar}"
: "${BITWIG_614_LIBS:?set BITWIG_614_LIBS to Bitwig Studio 6.1.4's libs.jar}"
: "${JAVA25:=/opt/bitwig-studio/lib/jre/bin/java}"
: "${JARS:=build/jars}"
KIT=$BML/modkit
WORK=build; OUT=out/$MOD

# The compile jars: Bitwig's classes made public, with the class-file version lowered to 65 so that
# the javac 21 can read them. Made once from your own Bitwig jars.
mkdir -p "$JARS"
if [ ! -f "$JARS/compile.jar" ] || [ ! -f "$JARS/libs.jar" ]; then
  "$JAVA25" -jar "$KIT/bml-modkit.jar" compile-jar "$BITWIG_614_JAR" "$JARS/compile-full.jar"
  python3 - "$JARS/compile-full.jar" "$JARS/compile.jar" "$BITWIG_614_LIBS" "$JARS/libs.jar" <<'PY'
import sys, zipfile
args = sys.argv[1:]
for src, dst in zip(args[0::2], args[1::2]):
    with zipfile.ZipFile(src) as zi, zipfile.ZipFile(dst, "w", zipfile.ZIP_DEFLATED) as zo:
        for info in zi.infolist():
            data = zi.read(info.filename)
            if info.filename.endswith(".class") and data[:4] == b"\xca\xfe\xba\xbe" \
                    and int.from_bytes(data[6:8], "big") > 65:
                data = data[:6] + (65).to_bytes(2, "big") + data[8:]
            zo.writestr(info, data)
PY
  rm -f "$JARS/compile-full.jar"
fi

rm -rf "$WORK/classes" "$WORK/hooks.json" "$OUT"; mkdir -p "$WORK/classes" "$OUT"
javac --release 21 -proc:none -encoding UTF-8 -implicit:none -sourcepath src \
  -cp "$JARS/compile.jar:$JARS/libs.jar:$KIT/bml-api.jar" \
  -d "$WORK/classes" $(find src -name '*.java')
"$JAVA25" -jar "$KIT/bml-modkit.jar" finish "$WORK/classes" "$WORK/hooks.json" \
  "$BITWIG_614_JAR" "$BITWIG_614_LIBS"
jar --create --file "$OUT/helper.jar" -C "$WORK/classes" .
python3 make_manifest.py mod.json "$WORK/hooks.json" "$OUT/mod.json"
cp README.md "$OUT/"
cp -r src build.json "$OUT/"
echo BUILD_OK

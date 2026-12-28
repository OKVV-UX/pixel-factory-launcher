#!/bin/sh
set -e
cd "$(dirname "$0")"
rm -rf build
mkdir -p build/classes
cp -r res/pc_res build/classes/pc_res
if javac --release 8 -version >/dev/null 2>&1; then
  JAVAC_OPTS="--release 8"
else
  JAVAC_OPTS="-source 8 -target 8"
fi
javac $JAVAC_OPTS -encoding UTF-8 -d build/classes $(find src -name '*.java')
cat > build/manifest.txt <<MANIFEST
Main-Class: com.dsh.mindustrylauncher.pc.Main
Implementation-Title: PixelFactoryLauncher-PC
Implementation-Version: 10.12
MANIFEST
jar cfm build/PixelFactoryLauncher-PC-10.12.jar build/manifest.txt -C build/classes .
echo "built build/PixelFactoryLauncher-PC-10.12.jar"

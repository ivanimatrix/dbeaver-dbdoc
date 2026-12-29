#!/bin/sh
# Uso: ./build.sh /ruta/a/dbeaver   (carpeta que contiene "plugins"; requiere JDK 25)
set -e
[ -d "$1/plugins" ] || { echo "Uso: $0 /ruta/a/dbeaver"; exit 1; }
rm -rf out && mkdir out
javac --release 25 -encoding UTF-8 -cp "$1/plugins/*" -d out src/dbdoc/*.java
cp plugin.xml plugin*.properties out/
cp -r src/dbdoc/messages out/dbdoc/
jar --create --file dbdoc_1.7.0.jar --manifest META-INF/MANIFEST.MF -C out .
echo "Creado dbdoc_1.7.0.jar"

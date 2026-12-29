#!/bin/sh
# Genera el repositorio de instalación en docs/ (GitHub Pages) y dbdoc-site.zip.
# Uso: ./site.sh /ruta/a/dbeaver     Requiere JDK 25 y zip.
set -e
[ -d "$1/plugins" ] || { echo "Uso: $0 /ruta/a/dbeaver"; exit 1; }
DBEAVER=$(cd "$1" && pwd)
HERE=$(cd "$(dirname "$0")" && pwd)
cd "$HERE"
./build.sh "$DBEAVER"
VERSION=$(sed -n 's/^Bundle-Version: *//p' META-INF/MANIFEST.MF)

TMP=$(mktemp -d)
mkdir -p "$TMP/source/plugins" "$TMP/source/features"
cp "dbdoc_$VERSION.jar" "$TMP/source/plugins/"
jar --create --file "$TMP/source/features/dbdoc.feature_$VERSION.jar" -C update-site feature.xml
rm -rf docs && mkdir docs

p2() {
  "$DBEAVER/dbeaver" -nosplash -consoleLog -data "$TMP/ws" "$@"
}
p2 -application org.eclipse.equinox.p2.publisher.FeaturesAndBundlesPublisher \
   -metadataRepository "file:$HERE/docs" -artifactRepository "file:$HERE/docs" \
   -source "$TMP/source" -publishArtifacts -compress
p2 -application org.eclipse.equinox.p2.publisher.CategoryPublisher \
   -metadataRepository "file:$HERE/docs" -categoryDefinition "file:$HERE/update-site/category.xml" -compress

touch docs/.nojekyll
(cd docs && zip -qr ../dbdoc-site.zip . -x .nojekyll)
rm -rf "$TMP" out
echo "Listo: docs/ y dbdoc-site.zip"

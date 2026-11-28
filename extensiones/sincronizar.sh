#!/usr/bin/env bash
# Copia el codigo de las extensiones a cada paquete de navegador.
#
# Fuentes:
# - compartido/                        -> archivos propios del popup.
# - src/main/resources/static/         -> qr-code.js y vendor/qrcode.js,
#   el mismo stack QR que usa la web (issue #7): un solo vendor y un
#   solo encoder PNG para todo el proyecto.
# - src/main/resources/static/         -> tema.css y fonts/, el mismo
#   tema (tokens de Rune) y las mismas fuentes que usa la web.
#
# Volver a ejecutar este script tras editar cualquiera de las fuentes;
# los tests verifican la consistencia byte a byte.
set -euo pipefail
cd "$(dirname "$0")"

STATIC="../src/main/resources/static"
SHARED_FILES="popup.html popup.css popup.js api.js"
FONT_FILES="inter-latin.woff2 ibm-plex-mono-400-latin.woff2 ibm-plex-mono-500-latin.woff2 Inter.OFL.txt IBMPlexMono.OFL.txt"

for target in chrome firefox; do
  for file in $SHARED_FILES; do
    cp "compartido/$file" "$target/$file"
  done
  cp "$STATIC/qr-code.js" "$target/qr-code.js"
  mkdir -p "$target/vendor"
  cp "$STATIC/vendor/qrcode.js" "$target/vendor/qrcode.js"
  cp "$STATIC/vendor/qrcode-generator.LICENSE.txt" "$target/vendor/qrcode-generator.LICENSE.txt"
  cp "$STATIC/tema.css" "$target/tema.css"
  mkdir -p "$target/fonts"
  for font in $FONT_FILES; do
    cp "$STATIC/fonts/$font" "$target/fonts/$font"
  done
done

echo "Sincronizados chrome/ y firefox/ (compartido/ + stack QR, tema y fuentes de la web)."

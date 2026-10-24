#!/usr/bin/env sh
set -eu
ROOT="$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)"
VERSION="9.5.0"
DIST="$ROOT/.gradle-dist/gradle-$VERSION"
if [ -x "$DIST/bin/gradle" ]; then
  exec "$DIST/bin/gradle" -p "$ROOT" "$@"
fi
if [ -n "${GRADLE_HOME:-}" ] && [ -x "$GRADLE_HOME/bin/gradle" ]; then
  exec "$GRADLE_HOME/bin/gradle" -p "$ROOT" "$@"
fi
if command -v gradle >/dev/null 2>&1; then
  exec gradle -p "$ROOT" "$@"
fi
if ! command -v java >/dev/null 2>&1; then
  echo "UNIS: Java is required. Install JDK 17+ and retry." >&2
  exit 1
fi
if ! command -v curl >/dev/null 2>&1 && ! command -v wget >/dev/null 2>&1; then
  echo "UNIS: curl or wget is required for first-time Gradle bootstrap." >&2
  exit 1
fi
mkdir -p "$ROOT/.gradle-dist"
TMP="$ROOT/.gradle-dist/gradle-$VERSION-bin.zip.tmp"
URL="https://services.gradle.org/distributions/gradle-$VERSION-bin.zip"
echo "UNIS: downloading Gradle $VERSION (first build only)..." >&2
if command -v curl >/dev/null 2>&1; then curl -fL --retry 3 -o "$TMP" "$URL"; else wget -O "$TMP" "$URL"; fi
rm -rf "$DIST"
if command -v unzip >/dev/null 2>&1; then unzip -q "$TMP" -d "$ROOT/.gradle-dist"; else
  echo "UNIS: unzip is required for first-time bootstrap." >&2; exit 1
fi
rm -f "$TMP"
exec "$DIST/bin/gradle" -p "$ROOT" "$@"

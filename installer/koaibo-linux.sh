#!/bin/sh
set -eu

cd "$(dirname "$0")"

if [ -z "${DISPLAY:-}" ]; then
    printf '%s\n' 'Koaibo needs an X11 display. On GNOME Wayland, enable XWayland and launch from the desktop session.' >&2
    exit 1
fi

java=java
if [ -n "${JAVA_HOME:-}" ]; then
    java="$JAVA_HOME/bin/java"
fi
if ! command -v "$java" >/dev/null 2>&1; then
    printf '%s\n' 'Install a Java 17 or newer desktop runtime (openjdk-17-jre on Ubuntu).' >&2
    exit 1
fi

jar=koaibo.jar
if [ "$#" -gt 0 ] && [ "$1" = "--editor" ]; then
    jar=mascot-editor.jar
    shift
fi
# The legacy X11 renderer reads the AWT visual ID to select an ARGB configuration.
exec "$java" --add-exports=java.desktop/sun.awt=ALL-UNNAMED -jar "$jar" "$@"

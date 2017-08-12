#!/bin/sh
# Java and Maven read ';' in a path as a list separator on Windows and then fail with a message about a
# missing class.
case "$PWD" in
  *";"*)
    echo "The folder path contains ';', which Java and Maven cannot build in. Move the app to a folder without it." >&2
    exit 1
    ;;
esac

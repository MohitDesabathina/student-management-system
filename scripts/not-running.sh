#!/bin/sh
# Called before anything rebuilds target/, which would pull the files out from under a running app.
# A Mac has lsof; Git Bash on Windows has not, and there a held jar cannot be renamed.
[ -f target/sms.jar ] || exit 0
if command -v lsof >/dev/null 2>&1; then
  lsof target/sms.jar >/dev/null 2>&1 || exit 0
elif mv target/sms.jar target/sms.jar.check 2>/dev/null; then
  mv target/sms.jar.check target/sms.jar
  exit 0
fi
echo "The app is still running from this folder. Stop it, with Ctrl+C in its window, then try again. Nothing was changed." >&2
exit 1

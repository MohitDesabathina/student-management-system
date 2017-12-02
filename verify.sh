#!/bin/sh
# fast: unit and concurrency tests on H2. full: also packaging and the smoke test.
set -eu
cd "$(dirname "$0")"
mode="${1:-fast}"
case "$mode" in
  fast | full) ;;
  *) echo "Usage: verify.sh [fast|full]" >&2; exit 2 ;;
esac
sh ./scripts/folder.sh
. ./scripts/env.sh
if [ "$mode" = fast ]; then
  "$MVNW" -o -B test
  exit
fi
sh ./scripts/not-running.sh
status=target/mysql-status.txt
rm -f "$status"
if [ -z "${MYSQL_TEST_URL:-}" ] && [ -f target/sms.jar ] && docker info >/dev/null 2>&1; then
  . ./scripts/mysql-up.sh
  export MYSQL_TEST_URL=jdbc:mysql://127.0.0.1:3307/sms_test MYSQL_TEST_USER=sms MYSQL_TEST_PASSWORD="$MYSQL_PASSWORD"
fi
build=0
"$MVNW" -o -B verify || build=$?
[ -f "$status" ] || { echo "MYSQL: FAIL - no status was written, see the build errors above."; exit 1; }
line=$(tr -d '\r' < "$status")
echo "$line"
[ "$build" = 0 ] || exit 1
case "$line" in
  "MYSQL: PASS"*) ;;
  "MYSQL: NOT RUN"*) [ "${REQUIRE_MYSQL:-0}" != 1 ] ;;
  *) exit 1 ;;
esac

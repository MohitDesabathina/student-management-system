#!/bin/sh
set -eu
cd "$(dirname "$0")"
case "${1:-}" in
  "" | full) ;;
  *) echo "Usage: run.sh [full]" >&2; exit 2 ;;
esac
. ./scripts/env.sh
[ -f target/sms.jar ] || { echo "Run ./setup.sh first." >&2; exit 1; }
if [ "${1:-}" = full ]; then
  # SMS_DB_URL, SMS_DB_USER and SMS_DB_PASSWORD use any MySQL 8.4; without them Docker provides one.
  if [ -z "${SMS_DB_URL:-}" ]; then
    . ./scripts/mysql-up.sh
    export SMS_DB_URL=jdbc:mysql://127.0.0.1:3307/sms SMS_DB_USER=sms SMS_DB_PASSWORD="$MYSQL_PASSWORD"
  fi
  "$JAVA" -Xmx512m -jar target/sms.jar init
fi
exec "$JAVA" -Xmx512m -jar target/sms.jar serve

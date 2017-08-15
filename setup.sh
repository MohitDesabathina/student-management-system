#!/bin/sh
# Run once with a network. Downloads into .runtime, builds, tests and creates the demo data.
set -eu
cd "$(dirname "$0")"
sh ./scripts/folder.sh
. ./scripts/env.sh
sh ./scripts/not-running.sh
"$MVNW" -B clean verify
"$JAVA" -jar target/sms.jar init
if docker info >/dev/null 2>&1; then
  "$JAVA" -jar target/sms.jar env
  docker compose pull
fi
echo "Setup finished. Start the app with ./run.sh"

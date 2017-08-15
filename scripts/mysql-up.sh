# Sourced by run.sh and verify.sh. Starts the Compose MySQL and sets MYSQL_PASSWORD. Needs JAVA and the jar.
docker info >/dev/null 2>&1 || {
  echo "The full profile needs Docker running, or SMS_DB_URL, SMS_DB_USER and SMS_DB_PASSWORD for a MySQL 8.4." >&2
  exit 1
}
"$JAVA" -jar target/sms.jar env
docker compose up -d --wait
MYSQL_PASSWORD=$(sed -n 's/^MYSQL_PASSWORD=//p' .env | tr -d '\r')

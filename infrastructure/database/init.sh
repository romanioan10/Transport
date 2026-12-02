#!/bin/sh
set -eu
psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname postgres \
  --set=identity_password="$IDENTITY_DB_PASSWORD" \
  --set=operations_password="$OPERATIONS_DB_PASSWORD" \
  --set=notification_password="$NOTIFICATION_DB_PASSWORD" <<'SQL'
CREATE ROLE identity LOGIN PASSWORD :'identity_password';
CREATE ROLE operations LOGIN PASSWORD :'operations_password';
CREATE ROLE notification LOGIN PASSWORD :'notification_password';
CREATE DATABASE identity OWNER identity;
CREATE DATABASE operations OWNER operations;
CREATE DATABASE notification OWNER notification;
REVOKE CONNECT ON DATABASE identity FROM PUBLIC;
REVOKE CONNECT ON DATABASE operations FROM PUBLIC;
REVOKE CONNECT ON DATABASE notification FROM PUBLIC;
GRANT CONNECT ON DATABASE identity TO identity;
GRANT CONNECT ON DATABASE operations TO operations;
GRANT CONNECT ON DATABASE notification TO notification;
SQL

-- A second database for `verify full`; its tests drop and recreate every table.
CREATE DATABASE IF NOT EXISTS sms_test;
GRANT ALL PRIVILEGES ON sms_test.* TO 'sms'@'%';

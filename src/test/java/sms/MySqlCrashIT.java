package sms;

import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import sms.db.Database;

@Tag("mysql")
@EnabledIfEnvironmentVariable(named = "MYSQL_TEST_URL", matches = ".+")
class MySqlCrashIT extends Crash {
    @BeforeEach
    void startEmpty() {
        TestDb.drop();
    }

    @Override
    Map<String, String> settings() {
        return Map.of("SMS_RUNTIME_DIR", runtime.toString(), "SMS_DB_URL", System.getenv("MYSQL_TEST_URL"),
                "SMS_DB_USER", System.getenv("MYSQL_TEST_USER"),
                "SMS_DB_PASSWORD", System.getenv("MYSQL_TEST_PASSWORD"));
    }

    @Override
    void deleteDatabase() {
        TestDb.drop();
    }

    @Override
    Database open() {
        return Database.open(System.getenv("MYSQL_TEST_URL"), System.getenv("MYSQL_TEST_USER"),
                System.getenv("MYSQL_TEST_PASSWORD"), 1, 3_000);
    }
}

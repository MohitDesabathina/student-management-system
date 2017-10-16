package sms.service;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import sms.TestDb;

@Tag("mysql")
@EnabledIfEnvironmentVariable(named = "MYSQL_TEST_URL", matches = ".+")
class MySqlEnrolmentRulesIT extends EnrolmentRules {
    @Override
    protected TestDb.Engine engine() {
        return TestDb.Engine.MYSQL;
    }
}

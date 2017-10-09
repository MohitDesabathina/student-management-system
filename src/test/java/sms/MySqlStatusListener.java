package sms;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.platform.engine.TestExecutionResult;
import org.junit.platform.engine.TestTag;
import org.junit.platform.launcher.TestExecutionListener;
import org.junit.platform.launcher.TestIdentifier;
import org.junit.platform.launcher.TestPlan;

/** Counts tests tagged mysql and writes the status file. Active only where the property is set. */
public final class MySqlStatusListener implements TestExecutionListener {
    private int tests;
    private int failures;

    @Override
    public void executionFinished(TestIdentifier identifier, TestExecutionResult result) {
        if (!identifier.getTags().contains(TestTag.create("mysql"))) {
            return;
        }
        if (identifier.isTest()) {
            tests++;
        }
        if (result.getStatus() != TestExecutionResult.Status.SUCCESSFUL) {
            failures++;
        }
    }

    @Override
    public void testPlanExecutionFinished(TestPlan plan) {
        String file = System.getProperty("sms.mysqlStatusFile");
        if (file == null) {
            return;
        }
        try {
            Files.writeString(Path.of(file),
                    MySqlStatus.line(System.getenv("MYSQL_TEST_URL"), tests, failures) + System.lineSeparator());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}

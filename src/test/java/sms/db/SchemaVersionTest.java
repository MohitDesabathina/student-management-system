package sms.db;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.sql.Connection;
import java.sql.SQLException;
import org.junit.jupiter.api.Test;
import sms.TestDb;

class SchemaVersionTest {
    @Test
    void wrongVersionRefusesToStartAndLeavesDataAlone() throws SQLException {
        try (TestDb t = TestDb.create(TestDb.Engine.H2)) {
            t.student();
            t.update("UPDATE schema_version SET version = 99");

            try (Connection c = t.db.dataSource().getConnection()) {
                IllegalStateException e = assertThrows(IllegalStateException.class, () -> Schema.verify(c));
                assertEquals("Database schema version is 99 but this build needs 3. The data was not touched. For demo data, delete the database (lite: .runtime/data) and run setup again.",
                        e.getMessage());
            }
            assertEquals(1, t.number("SELECT COUNT(*) FROM student"));
        }
    }
}

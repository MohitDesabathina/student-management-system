package sms.db;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

/** One schema file and a version number. A mismatch stops the app without touching data. */
public final class Schema {
    public static final int VERSION = 3;

    private Schema() {
    }

    public static boolean exists(Connection c) throws SQLException {
        try (ResultSet tables = c.getMetaData().getTables(c.getCatalog(), c.getSchema(), "schema_version", null)) {
            return tables.next();
        }
    }

    public static void createTables(Connection c) throws SQLException {
        try (Statement statement = c.createStatement()) {
            for (String sql : read().split(";")) {
                statement.execute(sql);
            }
        }
    }

    /** Written last, in the same transaction as the data, so a half-finished setup is detected. */
    public static void markComplete(Connection c) throws SQLException {
        try (Statement statement = c.createStatement()) {
            statement.executeUpdate("INSERT INTO schema_version (version) VALUES (" + VERSION + ")");
        }
    }

    public static void verify(Connection c) throws SQLException {
        if (!exists(c)) {
            throw new IllegalStateException("There is no database yet. Run setup first.");
        }
        try (Statement statement = c.createStatement();
                ResultSet row = statement.executeQuery("SELECT version FROM schema_version")) {
            if (!row.next()) {
                throw new IllegalStateException(
                        "An earlier setup did not finish. Delete the database (lite: .runtime/data) and run setup again.");
            }
            if (row.getInt(1) != VERSION) {
                throw new IllegalStateException("Database schema version is " + row.getInt(1)
                        + " but this build needs " + VERSION + ". The data was not touched. For demo data, delete"
                        + " the database (lite: .runtime/data) and run setup again.");
            }
        }
    }

    private static String read() {
        try (InputStream in = Schema.class.getResourceAsStream("/schema.sql")) {
            // Comment lines may hold semicolons, so drop them before splitting.
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).replaceAll("(?m)^--.*$", "");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}

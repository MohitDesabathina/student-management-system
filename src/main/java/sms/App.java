package sms;

import io.javalin.Javalin;
import io.javalin.util.JavalinBindException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.sql.SQLException;
import java.util.Map;
import java.util.stream.Collectors;
import sms.db.Database;
import sms.db.DatabaseException;
import sms.db.RetryLaterException;
import sms.db.Schema;
import sms.service.PasswordHasher;
import sms.service.SeedData;
import sms.web.WebApp;

/**
 * {@code init} creates the demo data once, {@code serve} runs the web app and {@code env} writes the
 * Compose passwords. The data is an H2 file in the runtime folder, or the database {@code SMS_DB_URL}
 * names (the full profile).
 */
public final class App {
    private static final int DEFAULT_PORT = 7070;
    /**
     * Default from the empirical pool evidence in SPEC.md and docs/benchmarks/pool.txt;
     * {@code -Dsms.poolSize} overrides it.
     */
    private static final int POOL_SIZE = Integer.getInteger("sms.poolSize", 10);
    private static final long CONNECTION_TIMEOUT_MS = 3_000;
    /** H2's error code for a database file that another process holds. */
    private static final int H2_ALREADY_OPEN = 90020;

    private App() {
    }

    public static void main(String[] args) {
        Path runtime = Path.of(env("SMS_RUNTIME_DIR", ".runtime")).toAbsolutePath();
        String externalUrl = env("SMS_DB_URL", "");
        try {
            if (externalUrl.isEmpty() && runtime.toString().contains(";")) {
                fail("The data folder " + runtime + " contains ';', which H2 cannot use in a path. Move the app,"
                        + " or set SMS_RUNTIME_DIR to a folder without it.");
            }
            switch (args.length == 1 ? args[0] : "") {
                case "init" -> init(runtime, externalUrl);
                case "serve" -> serve(runtime, externalUrl);
                case "env" -> composeEnv();
                default -> fail("Usage: init | serve | env");
            }
        } catch (IllegalStateException e) {
            fail(e.getMessage());
        } catch (JavalinBindException e) {
            fail("Port " + env("PORT", String.valueOf(DEFAULT_PORT))
                    + " is already in use. Set PORT to another number and try again.");
        } catch (SQLException e) {
            if (e.getErrorCode() == H2_ALREADY_OPEN) {
                fail("The data in " + runtime + " is in use by another copy of this app. Stop that copy first.");
            }
            // The query part of a URL may hold credentials, so it is never printed.
            fail("Cannot connect to the database at " + externalUrl.split("\\?")[0]
                    + ". Check that it is running and that SMS_DB_USER and SMS_DB_PASSWORD are right.");
        } catch (IOException | DatabaseException | RetryLaterException e) {
            fail(e.toString());
        }
    }

    private static void init(Path runtime, String externalUrl) throws IOException, SQLException {
        Files.createDirectories(runtime.resolve("data"));
        // The two profiles have their own data, so their logins are kept apart.
        Path file = runtime.resolve(externalUrl.isEmpty() ? "demo-logins.txt" : "demo-logins-full.txt");
        try (Database db = open(runtime, externalUrl)) {
            Map<String, String> logins = SeedData.initialise(db, new PasswordHasher(PasswordHasher.DEFAULT_ITERATIONS),
                    created -> writeLogins(file, created));
            System.out.println(logins.isEmpty()
                    ? "Data already exists; left unchanged."
                    : "Demo data created. Logins are in " + file);
        }
    }

    /** Runs before any data is created: a password that could not be written down must not be in use. */
    private static void writeLogins(Path file, Map<String, String> logins) {
        Path partial = file.resolveSibling(file.getFileName() + ".part");
        try {
            try {
                Files.writeString(partial, logins.entrySet().stream()
                        .map(e -> e.getKey() + " " + e.getValue())
                        .collect(Collectors.joining("\n", "# username password\n", "\n")));
                Files.move(partial, file, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(partial);
            }
        } catch (IOException e) {
            throw new IllegalStateException("Cannot write the demo logins to " + file + " ("
                    + e.getClass().getSimpleName() + "). No data was created; fix that and run setup again.", e);
        }
    }

    private static void serve(Path runtime, String externalUrl) throws SQLException {
        if (externalUrl.isEmpty() && !Files.exists(runtime.resolve("data").resolve("sms.mv.db"))) {
            fail("There is no database yet. Run setup first.");
        }
        int port = port();
        Database db = open(runtime, externalUrl);
        db.tx().run(c -> {
            Schema.verify(c);
            return null;
        });
        Javalin app = WebApp.start(db, new PasswordHasher(PasswordHasher.DEFAULT_ITERATIONS), port);
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            app.stop();
            db.close();
            System.out.println("Stopped.");
        }));
        System.out.println("Listening on http://127.0.0.1:" + app.port() + "  (Ctrl+C stops)");
    }

    private static void composeEnv() throws IOException {
        Path file = Path.of(".env").toAbsolutePath();
        if (ComposeEnv.createIfAbsent(file)) {
            System.out.println("Database passwords written to " + file);
        }
    }

    private static Database open(Path runtime, String externalUrl) throws SQLException {
        if (!externalUrl.isEmpty()) {
            return open(externalUrl, env("SMS_DB_USER", ""), env("SMS_DB_PASSWORD", ""));
        }
        // WRITE_DELAY=0: a commit is written out before the reply, so a killed process loses nothing it confirmed.
        String url = "jdbc:h2:file:" + runtime.resolve("data").resolve("sms").toString().replace('\\', '/')
                + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;LOCK_TIMEOUT=2000;WRITE_DELAY=0;DB_CLOSE_ON_EXIT=FALSE";
        return open(url, "sa", "");
    }

    private static Database open(String url, String user, String password) throws SQLException {
        Database.probe(url, user, password);
        return Database.open(url, user, password, POOL_SIZE, CONNECTION_TIMEOUT_MS);
    }

    private static int port() {
        String text = env("PORT", String.valueOf(DEFAULT_PORT));
        if (!text.matches("\\d{1,5}") || Integer.parseInt(text) > 65_535) {
            throw new IllegalStateException("PORT must be a number from 0 to 65535, not " + text);
        }
        return Integer.parseInt(text);
    }

    private static String env(String name, String fallback) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? fallback : value;
    }

    private static void fail(String message) {
        System.err.println(message);
        System.exit(1);
    }
}

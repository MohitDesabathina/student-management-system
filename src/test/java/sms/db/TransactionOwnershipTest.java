package sms.db;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** Keeps the documented rule true: production code opens, commits and rolls back only in {@link Tx}. */
class TransactionOwnershipTest {
    private static final Pattern TRANSACTION_CALL = Pattern.compile("\\.(commit|rollback|getConnection)\\(\\)");

    @Test
    void onlyTxOpensCommitsOrRollsBack() throws IOException {
        Path sources = Path.of("src", "main", "java");
        try (Stream<Path> files = Files.walk(sources)) {
            List<String> others = files.filter(file -> file.toString().endsWith(".java"))
                    .filter(file -> !file.endsWith(Path.of("sms", "db", "Tx.java")))
                    .filter(TransactionOwnershipTest::callsTheTransaction)
                    .map(file -> sources.relativize(file).toString().replace('\\', '/'))
                    .sorted()
                    .toList();

            assertEquals(List.of(), others);
        }
    }

    private static boolean callsTheTransaction(Path file) {
        try {
            return TRANSACTION_CALL.matcher(Files.readString(file)).find();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}

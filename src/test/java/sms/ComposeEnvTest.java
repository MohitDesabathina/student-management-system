package sms;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ComposeEnvTest {
    @TempDir
    Path folder;

    @Test
    void writesTwoRandomPasswordsOnceAndNeverReplacesThem() throws IOException {
        Path file = folder.resolve(".env");

        assertTrue(ComposeEnv.createIfAbsent(file));

        Map<String, String> values = Files.readAllLines(file).stream()
                .map(line -> line.split("=", 2))
                .collect(Collectors.toMap(p -> p[0], p -> p[1]));
        assertEquals(List.of("MYSQL_PASSWORD", "MYSQL_ROOT_PASSWORD"), values.keySet().stream().sorted().toList());
        assertTrue(values.get("MYSQL_PASSWORD").matches("[0-9a-f]{32}"));
        assertNotEquals(values.get("MYSQL_PASSWORD"), values.get("MYSQL_ROOT_PASSWORD"));
        String written = Files.readString(file);
        assertFalse(ComposeEnv.createIfAbsent(file));
        assertEquals(written, Files.readString(file));
    }
}

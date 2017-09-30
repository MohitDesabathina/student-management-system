package sms;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

final class SetupScriptTest {
    @Test
    void windowsSetupReturnsZeroExplicitlyAfterSuccess() throws IOException {
        String script = Files.readString(Path.of("setup.bat"));

        assertTrue(script.stripTrailing().endsWith("exit /b 0"),
                "The final echo preserves a failed Docker probe's error level; successful setup must exit explicitly.");
    }
}

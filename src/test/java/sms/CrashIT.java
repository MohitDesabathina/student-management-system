package sms;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Map;
import java.util.stream.Stream;
import sms.db.Database;

class CrashIT extends Crash {
    @Override
    Map<String, String> settings() {
        return Map.of("SMS_RUNTIME_DIR", runtime.toString());
    }

    @Override
    void deleteDatabase() throws IOException {
        try (Stream<Path> files = Files.walk(runtime.resolve("data"))) {
            for (Path file : files.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(file);
            }
        }
    }

    @Override
    Database open() {
        return Database.open("jdbc:h2:file:" + runtime.resolve("data").resolve("sms").toString().replace('\\', '/')
                + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;IFEXISTS=TRUE", "sa", "", 1, 3_000);
    }
}

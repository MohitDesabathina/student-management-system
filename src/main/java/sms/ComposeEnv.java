package sms;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.HexFormat;

/** The passwords Docker Compose reads from {@code .env} for the full profile's MySQL. */
final class ComposeEnv {
    private static final SecureRandom RANDOM = new SecureRandom();

    private ComposeEnv() {
    }

    /** False when the file is already there: a new password would lock the app out of its own data. */
    static boolean createIfAbsent(Path file) throws IOException {
        if (Files.exists(file)) {
            return false;
        }
        Files.writeString(file, "MYSQL_PASSWORD=" + password() + "\nMYSQL_ROOT_PASSWORD=" + password() + "\n");
        return true;
    }

    private static String password() {
        byte[] bytes = new byte[16];
        RANDOM.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }
}

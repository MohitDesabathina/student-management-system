package sms.repo;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Locale;
import java.util.Optional;
import sms.domain.Actor;
import sms.domain.Role;

public final class UserRepo {
    /** {@code username} is as stored, whatever letter case was typed. */
    public record Credentials(Actor actor, String username, String passwordHash) {
    }

    private UserRepo() {
    }

    /**
     * Ignores letter case and nothing else. The second comparison matters on MySQL, whose collation also
     * ignores accents and some invisible characters.
     */
    public static Optional<Credentials> find(Connection c, String username) throws SQLException {
        String key = username.toLowerCase(Locale.ROOT);
        return Sql.one(c, r -> new Stored(r.getString(1), new Credentials(
                        new Actor(r.getLong(2), Role.valueOf(r.getString(3)), r.getObject(4, Long.class)),
                        r.getString(5), r.getString(6))),
                "SELECT username_key, id, role, student_id, username, password_hash FROM app_user"
                        + " WHERE username_key = ?", key)
                .filter(stored -> stored.key().equals(key))
                .map(Stored::credentials);
    }

    private record Stored(String key, Credentials credentials) {
    }
}

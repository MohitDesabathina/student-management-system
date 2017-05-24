package sms.service;

import java.util.Optional;
import sms.db.Tx;
import sms.domain.Actor;
import sms.repo.UserRepo;

public final class AuthService {
    private final Tx tx;
    private final PasswordHasher hasher;
    /** Checked for unknown users so they take as long as a wrong password. */
    private final String dummyHash;

    public AuthService(Tx tx, PasswordHasher hasher) {
        this.tx = tx;
        this.hasher = hasher;
        this.dummyHash = hasher.hash("no such user");
    }

    /** An account whose password was right; {@code username} is as stored. */
    public record Account(Actor actor, String username) {
    }

    public Optional<Account> authenticate(String username, String password) {
        Optional<UserRepo.Credentials> found = tx.run(c -> UserRepo.find(c, username));
        boolean matches = hasher.matches(password, found.map(UserRepo.Credentials::passwordHash).orElse(dummyHash));
        if (matches && found.isPresent()) {
            return Optional.of(new Account(found.get().actor(), found.get().username()));
        }
        Long userId = found.map(f -> f.actor().userId()).orElse(null);
        // Only a name that matches an account is kept: what matches none may be a password typed in the wrong box.
        Audited.refused(tx, userId, "LOGIN", "user", userId,
                found.isPresent() ? "username=" + username : "no such account");
        return Optional.empty();
    }
}

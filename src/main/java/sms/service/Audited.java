package sms.service;

import java.sql.Connection;
import java.sql.SQLException;
import sms.db.Tx;
import sms.domain.Actor;
import sms.domain.Refusal;
import sms.repo.AuditRepo;

/** The one place where refused requests are written to the audit log. */
final class Audited {
    @FunctionalInterface
    interface Change<T> {
        T apply(Connection c) throws SQLException;
    }

    private Audited() {
    }

    /**
     * Runs a change; a refusal is rolled back and then recorded in a transaction of its own.
     * {@code subject} reads, in that transaction, who and what the request was about (see {@link AuditDetail}).
     */
    static <T> T run(Tx tx, Actor actor, String action, String entity, long entityId, Change<String> subject,
            Change<T> change) {
        try {
            return tx.run(change::apply);
        } catch (Refusal refusal) {
            refused(tx, actor.userId(), action, entity, entityId, refusal.code(), subject);
            throw refusal;
        }
    }

    static void refused(Tx tx, Long actorId, String action, String entity, long entityId, Refusal.Code reason,
            Change<String> subject) {
        tx.run(c -> {
            AuditRepo.insert(c, actorId, action, entity, entityId, "REFUSED", reason.name() + " " + subject.apply(c));
            return null;
        });
    }

    /** {@code actorId} is null when nobody is signed in. */
    static void refused(Tx tx, Long actorId, String action, String entity, Long entityId, String detail) {
        tx.run(c -> {
            AuditRepo.insert(c, actorId, action, entity, entityId, "REFUSED", detail);
            return null;
        });
    }
}

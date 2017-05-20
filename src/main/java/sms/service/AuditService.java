package sms.service;

import java.util.List;
import sms.db.Tx;
import sms.domain.Actor;
import sms.domain.Refusal;
import sms.domain.Role;
import sms.repo.AuditRepo;

/** Reading the log, and recording requests that were turned away. */
public final class AuditService {
    public static final int PAGE_SIZE = 50;

    public record Page(int number, List<AuditRepo.Entry> entries, boolean hasNext) {
    }

    private final Tx tx;

    public AuditService(Tx tx) {
        this.tx = tx;
    }

    /** Newest first; page numbers start at 1. */
    public Page page(Actor viewer, int number) {
        if (viewer.role() != Role.ADMIN) {
            throw new Refusal(Refusal.Code.FORBIDDEN, "Only an administrator reads the audit log.");
        }
        int page = Math.max(1, number);
        // One extra row tells whether there is a next page.
        List<AuditRepo.Entry> rows =
                tx.run(c -> AuditRepo.newest(c, PAGE_SIZE + 1, (page - 1L) * PAGE_SIZE));
        boolean more = rows.size() > PAGE_SIZE;
        return new Page(page, more ? rows.subList(0, PAGE_SIZE) : rows, more);
    }

    /** {@code actorId} is null when nobody is signed in. */
    public void refused(Long actorId, String action, String detail) {
        Audited.refused(tx, actorId, action, "request", null, detail);
    }
}

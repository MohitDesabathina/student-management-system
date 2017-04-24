package sms.service;

import java.util.List;
import sms.db.Tx;
import sms.domain.Actor;
import sms.domain.Refusal;
import sms.domain.Role;
import sms.repo.EnrolmentRepo;
import sms.repo.SectionRepo;

/** Who is in a section: for its own instructor and the administrator. */
public final class RosterService {
    public record Roster(SectionRepo.Summary section, List<EnrolmentRepo.Member> members) {
    }

    private final Tx tx;

    public RosterService(Tx tx) {
        this.tx = tx;
    }

    public Roster roster(Actor actor, long sectionId) {
        try {
            return tx.run(c -> {
                var section = SectionRepo.summary(c, sectionId);
                boolean admin = actor.role() == Role.ADMIN;
                boolean teaches = actor.role() == Role.INSTRUCTOR
                        && section.map(s -> s.instructorId() == actor.userId()).orElse(false);
                if (!admin && !teaches) {
                    // The same answer for a missing section, so ids are not revealed.
                    throw new Refusal(Refusal.Code.FORBIDDEN, "Only its instructor may see this roster.");
                }
                return new Roster(
                        section.orElseThrow(() -> new Refusal(Refusal.Code.NOT_FOUND, "No such section.")),
                        EnrolmentRepo.members(c, sectionId));
            });
        } catch (Refusal refusal) {
            if (refusal.code() == Refusal.Code.FORBIDDEN) {
                Audited.refused(tx, actor.userId(), "ROSTER", "section", sectionId, refusal.code(),
                        c -> AuditDetail.section(c, sectionId));
            }
            throw refusal;
        }
    }
}

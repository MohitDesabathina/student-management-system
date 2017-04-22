package sms.service;

import java.util.List;
import java.util.Map;
import sms.db.Tx;
import sms.domain.Actor;
import sms.domain.Prerequisites;
import sms.domain.Refusal;
import sms.domain.Role;
import sms.repo.CourseRepo;
import sms.repo.SectionRepo;
import sms.repo.StudentRepo;

/** Read-only views. */
public final class CatalogueService {
    private final Tx tx;

    public CatalogueService(Tx tx) {
        this.tx = tx;
    }

    public List<SectionRepo.Listed> sections(Actor viewer) {
        return tx.run(c -> SectionRepo.list(c, viewer.studentId()));
    }

    /** What each course requires, by course id. */
    public Map<Long, List<Prerequisites.Requirement>> prerequisites() {
        return tx.run(CourseRepo::allRequirements);
    }

    /** The administrator's lookup by student number. */
    public StudentRepo.Listed student(Actor viewer, String number) {
        if (viewer.role() != Role.ADMIN) {
            throw new Refusal(Refusal.Code.FORBIDDEN, "Only an administrator looks students up.");
        }
        return tx.run(c -> StudentNumbers.require(c, number));
    }
}

package sms.web;

import java.util.Objects;
import sms.domain.Actor;
import sms.domain.Role;
import sms.repo.SectionRepo;
import sms.service.EnrolmentService;
import sms.service.GradeService;

/** The words shown after a change and at the top of an error page. */
final class Messages {
    private Messages() {
    }

    static String enrolled(Actor actor, EnrolmentService.Enrolment e) {
        if (actor.role() == Role.STUDENT) {
            return e.changed()
                    ? "Enrolled in " + name(e.section()) + "."
                    : "You are already enrolled in " + name(e.section()) + "; nothing changed.";
        }
        String who = e.student().number() + ", " + e.student().fullName();
        return e.changed()
                ? "Enrolled " + who + ", in " + name(e.section()) + "."
                : who + ", is already enrolled in " + name(e.section()) + "; nothing changed.";
    }

    static String dropped(Actor actor, EnrolmentService.Enrolment e) {
        if (actor.role() == Role.STUDENT) {
            return e.changed()
                    ? "Dropped " + name(e.section()) + "."
                    : "You had already dropped " + name(e.section()) + "; nothing changed.";
        }
        String who = e.student().number() + ", " + e.student().fullName();
        return e.changed()
                ? "Dropped " + who + ", from " + name(e.section()) + "."
                : who + ", had already dropped " + name(e.section()) + "; nothing changed.";
    }

    static String imported(int count) {
        return "Imported " + count + (count == 1 ? " student." : " students.");
    }

    static String capacity(EnrolmentService.Capacity c) {
        return c.previous() == c.current()
                ? "Capacity of " + name(c.section()) + " is already " + c.current() + "; nothing changed."
                : "Capacity of " + name(c.section()) + " changed from " + c.previous() + " to " + c.current() + ".";
    }

    static String graded(GradeService.Graded g) {
        String what = "Grade for " + g.student().number() + ", " + g.student().fullName() + ", in "
                + name(g.section());
        return g.current().equals(g.previous())
                ? what + " is already " + g.current() + "; nothing changed."
                : what + " changed from " + Objects.requireNonNullElse(g.previous(), "none") + " to "
                        + g.current() + ".";
    }

    private static String name(SectionRepo.Summary section) {
        return section.code() + " " + section.title() + ", " + section.termCode();
    }

    /** A heading in words for an error code; the code itself stays on the page as a reference. */
    static String heading(String code) {
        return switch (code) {
            case "FULL" -> "Section is full";
            case "CLOSED" -> "Enrolment is closed";
            case "DUPLICATE_COURSE" -> "Already enrolled in this course";
            case "PREREQUISITE" -> "Prerequisite not met";
            case "GRADED" -> "Already graded";
            case "BELOW_SEATS" -> "Capacity is too low";
            case "STALE" -> "The grade has changed";
            case "INVALID" -> "Check what you entered";
            case "TOO_LARGE" -> "File is too large";
            case "NOT_FOUND" -> "Not found";
            case "FORBIDDEN" -> "Not allowed";
            case "BUSY" -> "The system is busy";
            case "UNAVAILABLE" -> "The database is unavailable";
            case "UNKNOWN" -> "We cannot tell if it was saved";
            default -> "Something went wrong";
        };
    }
}

package sms.domain;

import java.util.Locale;

/** How people tell sections apart: the course code and the section's number within its term, as CS101-02. */
public final class SectionCode {
    private SectionCode() {
    }

    public static String of(String courseCode, int sectionNo) {
        return String.format(Locale.ROOT, "%s-%02d", courseCode, sectionNo);
    }
}

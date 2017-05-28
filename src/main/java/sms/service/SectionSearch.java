package sms.service;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import sms.domain.Actor;
import sms.domain.Refusal;
import sms.domain.Role;
import sms.repo.SectionRepo.Listed;

/** Filters the signed-in viewer's catalogue without looking up any other student's status. */
public record SectionSearch(String query, String view, List<Listed> rows, int total,
        int available, int full, int remaining) {
    private static final Set<String> VIEWS = Set.of("all", "open", "full", "closed", "mine");

    public static SectionSearch apply(Actor viewer, List<Listed> catalogue, String text, String mode) {
        String q = text == null ? "" : text.strip();
        String view = mode == null ? "all" : mode;
        if (q.length() > 80 || q.chars().anyMatch(Character::isISOControl)
                || !VIEWS.contains(view) || view.equals("mine") && viewer.role() == Role.ADMIN) {
            throw new Refusal(Refusal.Code.INVALID, "Choose a valid filter and up to 80 search characters.");
        }
        var tokens = q.toLowerCase(Locale.ROOT).split("\\s+");
        var matched = catalogue.stream().filter(row -> {
            if (q.isEmpty()) return true;
            String fields = (row.code() + " " + row.title() + " " + row.termCode()
                    + " " + row.instructor()).toLowerCase(Locale.ROOT);
            for (String token : tokens) {
                if (!fields.contains(token)) return false;
            }
            return true;
        }).toList();
        int available = 0;
        int full = 0;
        int remaining = 0;
        for (var row : matched) {
            if (!row.open()) continue;
            if (row.seatsLeft() > 0) {
                available++;
                remaining += row.seatsLeft();
            } else {
                full++;
            }
        }
        var filtered = matched.stream().filter(row -> switch (view) {
            case "open" -> row.open() && row.seatsLeft() > 0;
            case "full" -> row.open() && row.seatsLeft() <= 0;
            case "closed" -> !row.open();
            case "mine" -> viewer.role() == Role.STUDENT ? row.enrolled() : row.instructorId() == viewer.userId();
            default -> true;
        });
        if (view.equals("open")) {
            filtered = filtered.sorted(Comparator.comparingInt(Listed::seatsLeft).thenComparing(Listed::label));
        }
        return new SectionSearch(q, view, filtered.toList(), matched.size(), available, full, remaining);
    }
}

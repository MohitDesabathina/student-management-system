package sms.web;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import sms.Browser;

/** Every declared route, called by every kind of user. A new route fails this test until listed here. */
class RouteRoleMatrixTest extends WebFixture {
    private static final Set<String> EVERYONE = Set.of("anonymous", "ann", "ivy", "root");
    private static final Set<String> SIGNED_IN = Set.of("ann", "ivy", "root");

    private Map<String, Set<String>> expected() {
        Map<String, Set<String>> routes = new LinkedHashMap<>();
        routes.put("GET /", SIGNED_IN);
        routes.put("GET /login", EVERYONE);
        routes.put("POST /login", EVERYONE);
        routes.put("POST /logout", SIGNED_IN);
        routes.put("GET /sections", SIGNED_IN);
        routes.put("POST /sections/{id}/enrol", Set.of("ann", "root"));
        routes.put("POST /enrolments/{id}/drop", Set.of("ann", "root"));
        routes.put("POST /sections/{id}/capacity", Set.of("root"));
        routes.put("GET /sections/{id}/roster", Set.of("ivy", "root"));
        routes.put("GET /admin/audit", Set.of("root"));
        routes.put("GET /admin/import", Set.of("root"));
        routes.put("POST /admin/import", Set.of("root"));
        routes.put("POST /enrolments/{id}/grade", Set.of("ivy"));
        routes.put("GET /students/{id}/transcript", Set.of("ann", "root"));
        routes.put("GET /admin/students", Set.of("root"));
        routes.put("GET /style.css", EVERYONE);
        return routes;
    }

    @Test
    void theDeclaredRoutesAreExactlyTheExpectedOnes() {
        assertEquals(expected().keySet(), declared.stream()
                .map(r -> r.method() + " " + r.path()).collect(Collectors.toSet()));
    }

    @Test
    void eachRouteLetsInItsRolesAndNobodyElse() throws Exception {
        List<Executable> cells = new ArrayList<>();
        for (var route : expected().entrySet()) {
            String method = route.getKey().split(" ")[0];
            String path = concrete(route.getKey().split(" ")[1]);
            for (String who : EVERYONE) {
                Browser browser = who.equals("anonymous") ? anonymous() : signedIn(who);
                HttpResponse<String> response = method.equals("GET") ? browser.get(path)
                        : browser.post(path, "studentNumber=s1"
                                + "&capacity=6&grade=B&expectedGrade=&username=ann&password=pw-ann");
                String cell = who + " " + route.getKey() + " -> " + response.statusCode();
                String location = response.headers().firstValue("location").orElse("");
                cells.add(() -> {
                    if (route.getValue().contains(who)) {
                        assertNotEquals(403, response.statusCode(), cell);
                        assertNotEquals(404, response.statusCode(), cell);
                        assertNotEquals("/login", who.equals("anonymous") || path.equals("/logout") ? "" : location,
                                cell);
                    } else if (who.equals("anonymous")) {
                        assertEquals("/login", location, cell);
                    } else {
                        assertEquals(403, response.statusCode(), cell);
                    }
                });
            }
        }
        assertAll(cells);
    }

    private String concrete(String path) {
        if (path.startsWith("/students")) {
            return path.replace("{id}", String.valueOf(ann));
        }
        return path.startsWith("/enrolments")
                ? path.replace("{id}", String.valueOf(annsEnrolment))
                : path.replace("{id}", String.valueOf(section));
    }
}

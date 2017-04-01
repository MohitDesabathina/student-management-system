package sms.web;

import io.javalin.config.RoutesConfig;
import io.javalin.http.Handler;
import java.util.List;

/** Default deny: a route cannot be registered without naming its roles. */
final class Routes {
    record Declared(String method, String path, List<Access> roles) {
    }

    private final RoutesConfig routes;
    private final List<Declared> declared;

    Routes(RoutesConfig routes, List<Declared> declared) {
        this.routes = routes;
        this.declared = declared;
    }

    void get(String path, Handler handler, Access... roles) {
        declare("GET", path, roles);
        routes.get(path, handler, roles);
    }

    void post(String path, Handler handler, Access... roles) {
        declare("POST", path, roles);
        routes.post(path, handler, roles);
    }

    private void declare(String method, String path, Access[] roles) {
        requireRoles(method, path, roles);
        declared.add(new Declared(method, path, List.of(roles)));
    }

    static void requireRoles(String method, String path, Access... roles) {
        if (roles.length == 0) {
            throw new IllegalArgumentException(method + " " + path + " declares no role");
        }
    }
}

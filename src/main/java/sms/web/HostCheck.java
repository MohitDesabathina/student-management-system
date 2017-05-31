package sms.web;

import io.javalin.http.Context;
import io.javalin.http.HttpStatus;

/**
 * Serves only requests addressed to loopback on this port. A page elsewhere that points its own name
 * at 127.0.0.1 (DNS rebinding) sends that name as Host and is turned away.
 */
final class HostCheck {
    private HostCheck() {
    }

    static void check(Context ctx) {
        int port = ctx.req().getLocalPort();
        String host = ctx.header("Host");
        if (host != null && port == 80) {
            host = host.endsWith(":80") ? host : host + ":80";
        }
        if (!("127.0.0.1:" + port).equals(host) && !("localhost:" + port).equalsIgnoreCase(host)) {
            ctx.status(HttpStatus.BAD_REQUEST).result("Unknown host.");
            ctx.skipRemainingHandlers();
        }
    }
}

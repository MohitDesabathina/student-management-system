package sms.web;

import org.eclipse.jetty.http.HttpFields;
import org.eclipse.jetty.server.HttpConfiguration;
import org.eclipse.jetty.server.Request;
import org.eclipse.jetty.server.Response;
import org.eclipse.jetty.server.Server;
import org.eclipse.jetty.server.handler.ErrorHandler;
import org.eclipse.jetty.util.Callback;

/**
 * Sent with every answer. Set below the request handlers, so that error pages, static files and requests
 * Jetty turns away before any route carry them too.
 */
final class SecurityHeaders {
    /** The pages use one local stylesheet and plain forms: no script, image, font or frame. */
    private static final String POLICY =
            "default-src 'none'; style-src 'self'; form-action 'self'; base-uri 'none'; frame-ancestors 'none'";

    private SecurityHeaders() {
    }

    /** Every request Jetty accepts. */
    static void addTo(HttpConfiguration http) {
        http.addCustomizer((request, headers) -> {
            put(headers);
            return request;
        });
    }

    /** A request Jetty cannot accept, such as an illegal address, never reaches the customizers above. */
    static void addTo(Server server) {
        server.setErrorHandler(new ErrorHandler() {
            @Override
            public boolean handle(Request request, Response response, Callback callback) throws Exception {
                put(response.getHeaders());
                return super.handle(request, response, callback);
            }
        });
    }

    private static void put(HttpFields.Mutable headers) {
        headers.put("Content-Security-Policy", POLICY);
        headers.put("X-Frame-Options", "DENY");
        headers.put("X-Content-Type-Options", "nosniff");
        headers.put("Referrer-Policy", "no-referrer");
    }
}

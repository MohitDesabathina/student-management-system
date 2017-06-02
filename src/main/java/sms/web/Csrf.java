package sms.web;

import io.javalin.http.Context;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/** One random token per session; every form sends it back. */
final class Csrf {
    private static final String KEY = "csrf";
    private static final SecureRandom RANDOM = new SecureRandom();

    private Csrf() {
    }

    static String token(Context ctx) {
        String token = ctx.sessionAttribute(KEY);
        if (token == null) {
            token = renew(ctx);
        }
        return token;
    }

    static String renew(Context ctx) {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        ctx.sessionAttribute(KEY, token);
        return token;
    }

    static boolean matches(Context ctx) {
        String expected = ctx.sessionAttribute(KEY);
        String sent = ctx.formParam(KEY);
        return expected != null && sent != null && MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8), sent.getBytes(StandardCharsets.UTF_8));
    }
}

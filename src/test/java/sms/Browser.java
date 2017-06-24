package sms;

import java.io.IOException;
import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** One cookie jar. {@link #post} sends the session's CSRF token the way a form would. */
public final class Browser {
    private static final Pattern TOKEN = Pattern.compile("name=\"csrf\" value=\"([^\"]+)\"");
    private static final String BOUNDARY = "sms-test-boundary";

    private final HttpClient client = HttpClient.newBuilder().cookieHandler(new CookieManager()).build();
    private final String base;

    public Browser(int port) {
        this.base = "http://127.0.0.1:" + port;
    }

    public HttpResponse<String> get(String path) throws IOException, InterruptedException {
        return client.send(HttpRequest.newBuilder(URI.create(base + path)).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    /** The token on the sign-in page, which every page of the same session shares. */
    public String token() throws IOException, InterruptedException {
        Matcher matcher = TOKEN.matcher(get("/login").body());
        if (!matcher.find()) {
            throw new AssertionError("no CSRF token on the sign-in page");
        }
        return matcher.group(1);
    }

    public HttpResponse<String> post(String path, String form) throws IOException, InterruptedException {
        return postRaw(path, form + "&csrf=" + token());
    }

    public HttpResponse<String> postRaw(String path, String form) throws IOException, InterruptedException {
        return client.send(HttpRequest.newBuilder(URI.create(base + path))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form)).build(), HttpResponse.BodyHandlers.ofString());
    }

    public HttpResponse<String> signIn(String user, String password) throws IOException, InterruptedException {
        return post("/login", "username=" + user + "&password=" + password);
    }

    /** A file upload the way the import form sends it. */
    public HttpResponse<String> upload(String path, String file) throws IOException, InterruptedException {
        return uploadRaw(path, token(), file);
    }

    public HttpResponse<String> uploadRaw(String path, String token, String file)
            throws IOException, InterruptedException {
        return send(path, HttpRequest.BodyPublishers.ofByteArray(multipart(token, file)));
    }

    /** As {@link #upload}, optionally chunked so that no Content-Length is sent. */
    public HttpResponse<String> upload(String path, String file,
            Function<byte[], HttpRequest.BodyPublisher> publisher, boolean chunked)
            throws IOException, InterruptedException {
        HttpRequest.BodyPublisher body = publisher.apply(multipart(token(), file));
        return send(path, chunked ? HttpRequest.BodyPublishers.fromPublisher(body) : body);
    }

    private HttpResponse<String> send(String path, HttpRequest.BodyPublisher body)
            throws IOException, InterruptedException {
        return client.send(HttpRequest.newBuilder(URI.create(base + path))
                .header("Content-Type", "multipart/form-data; boundary=" + BOUNDARY)
                .POST(body).build(), HttpResponse.BodyHandlers.ofString());
    }

    private static byte[] multipart(String token, String file) {
        return ("--" + BOUNDARY + "\r\nContent-Disposition: form-data; name=\"csrf\"\r\n\r\n" + token
                + "\r\n--" + BOUNDARY + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"s.csv\""
                + "\r\nContent-Type: text/csv\r\n\r\n" + file + "\r\n--" + BOUNDARY + "--\r\n")
                .getBytes(StandardCharsets.UTF_8);
    }
}

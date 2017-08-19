package sms.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.IOException;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

/** A page on another site that resolves to 127.0.0.1 sends its own name as Host. */
class HostCheckTest extends WebFixture {
    @Test
    void onlyLoopbackNamesOnThisPortAreServed() throws IOException {
        int port = app.port();

        assertEquals(200, status("127.0.0.1:" + port, "/login"));
        assertEquals(200, status("localhost:" + port, "/login"));
        assertEquals(400, status("evil.example.test:" + port, "/login"));
        assertEquals(400, status("127.0.0.1:" + (port + 1), "/login"));
        assertEquals(400, status("127.0.0.1", "/login"));
        assertEquals(400, status("evil.example.test", "/no-such-page"));
    }

    private int status(String host, String path) throws IOException {
        try (Socket socket = new Socket("127.0.0.1", app.port())) {
            socket.getOutputStream().write(("GET " + path + " HTTP/1.1\r\nHost: " + host
                    + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            String reply = new String(socket.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            int status = Integer.parseInt(reply.split(" ")[1]);
            if (status == 400) {
                assertFalse(reply.contains("<form"), "the page itself must not be served");
            }
            return Integer.parseInt(reply.split(" ")[1]);
        }
    }
}

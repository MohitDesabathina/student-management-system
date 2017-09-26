package sms;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedReader;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Starts the packaged jar the way the scripts do, and stops every process it started. */
final class Jar implements AutoCloseable {
    private static final Pattern LISTENING = Pattern.compile("Listening on http://127\\.0\\.0\\.1:(\\d+)");

    private final Map<String, String> environment;
    private final List<Process> started = new ArrayList<>();

    /** {@code environment} is added to each process; database settings of the caller's shell are not. */
    Jar(Map<String, String> environment) {
        this.environment = environment;
    }

    Process launch(String command, String port) throws IOException {
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        ProcessBuilder builder = new ProcessBuilder(java, "-jar",
                Path.of("target", "sms.jar").toAbsolutePath().toString(), command).redirectErrorStream(true);
        builder.environment().keySet().removeIf(name -> name.startsWith("SMS_"));
        builder.environment().putAll(environment);
        builder.environment().put("PORT", port);
        Process process = builder.start();
        started.add(process);
        return process;
    }

    static String assertExit(Process process, int code, String message) throws Exception {
        assertTrue(process.waitFor(60, TimeUnit.SECONDS), "did not exit; expected " + message);
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertEquals(code, process.exitValue(), output);
        assertTrue(output.contains(message), output);
        return output;
    }

    static int awaitPort(Process server) throws IOException {
        BufferedReader output = server.inputReader(StandardCharsets.UTF_8);
        StringBuilder seen = new StringBuilder();
        for (String line = output.readLine(); line != null; line = output.readLine()) {
            seen.append(line).append('\n');
            Matcher matcher = LISTENING.matcher(line);
            if (matcher.find()) {
                return Integer.parseInt(matcher.group(1));
            }
        }
        throw new AssertionError("server exited without listening:\n" + seen);
    }

    static void kill(Process server) throws InterruptedException {
        server.destroyForcibly().waitFor(10, TimeUnit.SECONDS);
    }

    static Map<String, String> logins(Path file) throws IOException {
        return Files.readAllLines(file).stream()
                .filter(line -> !line.startsWith("#"))
                .map(line -> line.split(" "))
                .collect(Collectors.toMap(parts -> parts[0], parts -> parts[1]));
    }

    /** Signs in as the first student, enrols in one section and returns once the server has confirmed it. */
    static void enrolOnce(int port, Map<String, String> logins) throws Exception {
        Browser student = signIn(port, "s0001", logins.get("s0001"));
        Matcher form = Pattern.compile("action=\"/sections/(\\d+)/enrol\"")
                .matcher(student.get("/sections").body());
        assertTrue(form.find(), "no section to enrol in");
        assertEquals(303, student.post("/sections/" + form.group(1) + "/enrol", "").statusCode());
        assertEquals(2, enrolled(port, logins), "one new enrolment beside the graded one");
    }

    static int enrolled(int port, Map<String, String> logins) throws Exception {
        String page = signIn(port, "s0001", logins.get("s0001")).get("/sections").body();
        // The page says "Enrolled" once per enrolment.
        return page.split("Enrolled", -1).length - 1;
    }

    static void assertLoopbackOnly(int port) throws IOException {
        for (NetworkInterface face : Collections.list(NetworkInterface.getNetworkInterfaces())) {
            if (!face.isUp() || face.isLoopback()) {
                continue;
            }
            for (InetAddress address : Collections.list(face.getInetAddresses())) {
                if (address.getAddress().length == 4) {
                    assertThrows(IOException.class, () -> {
                        try (Socket socket = new Socket()) {
                            socket.connect(new InetSocketAddress(address, port), 500);
                        }
                    }, "must not listen on " + address);
                }
            }
        }
    }

    private static Browser signIn(int port, String user, String password) throws Exception {
        Browser browser = new Browser(port);
        assertEquals(303, browser.signIn(user, password).statusCode());
        return browser;
    }

    @Override
    public void close() {
        for (Process process : started) {
            // Forcible: a test that ends early must not leave a server behind.
            process.destroyForcibly().onExit().orTimeout(10, TimeUnit.SECONDS).join();
        }
    }
}

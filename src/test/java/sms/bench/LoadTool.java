package sms.bench;

import java.io.IOException;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import jdk.jfr.consumer.RecordedEvent;
import jdk.jfr.consumer.RecordingFile;
import sms.Browser;
import sms.db.Database;
import sms.db.Schema;
import sms.service.PasswordHasher;

/**
 * Measures the performance targets of SPEC.md against the packaged jar. Run from the app folder, after
 * {@code verify full} has built it, with {@code target/sms.jar}, {@code target/test-classes} and
 * {@code target/lib/*} on the class path: {@code java sms.bench.LoadTool spread|hot|sections|start <runs>} or
 * {@code java sms.bench.LoadTool import <runs> <rows in the file> <students already stored>}.
 * Its data goes to {@code target/bench}; {@code start} uses the demo data that setup made.
 * {@code -Dbench.pool=N} runs the server with a connection pool of N. There is no warm-up: each run starts a
 * fresh server, and the first requests of a run are timed like the rest.
 *
 * <p>With {@code -Dbench.jfr=true}, {@code spread} and {@code hot} also record the server with JDK Flight
 * Recorder and print where requests waited. Recording slows the server, so take latency from plain runs.
 */
public final class LoadTool {
    private static final int REQUESTS = 2000;
    private static final int CLIENTS = 50;
    private static final int SECTIONS = 20;
    private static final boolean FLIGHT_RECORDER = Boolean.getBoolean("bench.jfr");
    private static final int LARGE_STUDENTS = 5200;
    /** Courses passed in an earlier term, of which every open course requires two. */
    private static final int PASSED_COURSES = 4;
    private static final String POOL = System.getProperty("bench.pool");
    private static final Path WORK = Path.of("target", "bench").toAbsolutePath();
    private static final String PASSWORD = UUID.randomUUID().toString();
    /** When the last batch of requests ran, so a flight recording can be read for that time only. */
    private static Instant[] window;

    private LoadTool() {
    }

    public static void main(String[] args) throws Exception {
        if (args.length != (args.length > 0 && args[0].equals("import") ? 4 : 2)) {
            throw new IllegalArgumentException("Usage: spread|hot|sections|start <runs>, import <runs> <rows> <stored>");
        }
        int runs = Integer.parseInt(args[1]);
        List<Long> nanos = new ArrayList<>();
        Map<Integer, Integer> statuses = new TreeMap<>();
        for (int run = 1; run <= runs; run++) {
            List<Long> one = switch (args[0]) {
                case "spread" -> enrol(SECTIONS, statuses);
                case "hot" -> enrol(1, statuses);
                case "sections" -> adminSections(statuses);
                case "import" -> List.of(importRows(Integer.parseInt(args[2]), Integer.parseInt(args[3]), statuses));
                case "start" -> List.of(startToFirstPage(statuses));
                default -> throw new IllegalArgumentException("Unknown workload " + args[0]);
            };
            System.out.println("run " + run + ": " + summary(one));
            nanos.addAll(one);
        }
        System.out.println(args[0] + " all runs: " + summary(nanos) + " statuses=" + statuses);
    }

    /** Nearest-rank percentiles, in milliseconds. */
    private static String summary(List<Long> nanos) {
        long[] sorted = nanos.stream().mapToLong(Long::longValue).sorted().toArray();
        return "n=" + sorted.length + " p50=" + millis(sorted, 50) + " p95=" + millis(sorted, 95)
                + " p99=" + millis(sorted, 99) + " max=" + millis(sorted, 100) + " (ms)";
    }

    private static long millis(long[] sorted, int percentile) {
        int rank = (int) Math.ceil(percentile / 100.0 * sorted.length);
        return Math.round(sorted[Math.max(0, rank - 1)] / 1e6);
    }

    /** Admin enrolments of 2,000 different students, spread evenly over the sections; every one succeeds. */
    private static List<Long> enrol(int sections, Map<Integer, Integer> statuses) throws Exception {
        Path runtime = freshData(sections, REQUESTS / sections, REQUESTS, true);
        try (Server server = Server.jar(runtime)) {
            List<Long> nanos = load(statuses, () -> {
                Browser admin = signIn(server.port);
                String token = admin.token();
                // Ids start at 1 in a fresh database.
                return n -> admin.postRaw("/sections/" + (n % sections + 1) + "/enrol",
                        "studentNumber=b" + (n + 1) + "&csrf=" + token).statusCode();
            });
            if (FLIGHT_RECORDER) {
                System.out.printf("mean latency: %.1f ms%n",
                        nanos.stream().mapToLong(Long::longValue).average().orElse(0) / 1e6);
                printWaits(server.dumpRecording());
            }
            return nanos;
        }
    }

    /** Sums, per request, the time server threads spent in each kind of wait while the batch ran. */
    private static void printWaits(Path recording) throws IOException {
        Map<String, long[]> waits = new TreeMap<>();
        try (RecordingFile file = new RecordingFile(recording)) {
            while (file.hasMoreEvents()) {
                RecordedEvent event = file.readEvent();
                String kind = kind(event);
                if (kind == null || event.getStartTime().isBefore(window[0])
                        || event.getStartTime().isAfter(window[1])) {
                    continue;
                }
                long[] total = waits.computeIfAbsent(kind, k -> new long[3]);
                long nanos = event.getDuration().toNanos();
                total[0]++;
                total[1] += nanos;
                total[2] = Math.max(total[2], nanos);
            }
        }
        System.out.println("kind of wait                     events   ms per request   longest ms");
        waits.forEach((kind, total) -> System.out.printf("%-32s %6d %16.2f %12.1f%n",
                kind, total[0], total[1] / 1e6 / REQUESTS, total[2] / 1e6));
    }

    /** Null for events that are no part of serving a request. Classified by what is on the stack. */
    private static String kind(RecordedEvent event) {
        String type = event.getEventType().getName();
        if (!type.startsWith("jdk.Thread") && !type.startsWith("jdk.Java") && !type.startsWith("jdk.File")
                || event.getStackTrace() == null) {
            return null;
        }
        List<String> frames = event.getStackTrace().getFrames().stream()
                .map(f -> f.getMethod().getType().getName() + "." + f.getMethod().getName())
                .toList();
        // Idle threads wait too; only those inside a request count.
        if (frames.stream().noneMatch(f -> f.startsWith("sms."))) {
            return null;
        }
        if (frames.stream().anyMatch(f -> f.startsWith("com.zaxxer.hikari.util.ConcurrentBag.borrow"))) {
            return "1 free pool connection";
        }
        if (frames.stream().anyMatch(f -> f.startsWith("org.h2.mvstore.tx.Transaction.waitFor"))) {
            return "2 H2 row lock";
        }
        if (type.startsWith("jdk.File")) {
            return "4 " + type.substring(4) + " in the request";
        }
        return frames.stream().anyMatch(f -> f.startsWith("org.h2.")) ? "3 H2 internal locks" : "5 other";
    }

    /** The administrator's section page with the students one maximum import leaves behind. */
    private static List<Long> adminSections(Map<Integer, Integer> statuses) throws Exception {
        Path runtime = freshData(SECTIONS, 100, LARGE_STUDENTS, true);
        try (Server server = Server.jar(runtime)) {
            System.out.println("page characters: " + signIn(server.port).get("/sections").body().length());
            return load(statuses, () -> {
                Browser admin = signIn(server.port);
                return n -> admin.get("/sections").statusCode();
            });
        }
    }

    /** Sends one client's request number {@code n} and returns the status. */
    private interface Request {
        int send(int n) throws Exception;
    }

    private interface Client {
        Request open() throws Exception;
    }

    /**
     * Closed loop: each of the {@link #CLIENTS} clients sends its next request only when the last one is
     * answered. Times every request and prints the throughput of the whole batch.
     */
    private static List<Long> load(Map<Integer, Integer> statuses, Client client) throws Exception {
        List<Request> requests = new ArrayList<>();
        for (int i = 0; i < CLIENTS; i++) {
            requests.add(client.open());
        }
        AtomicInteger next = new AtomicInteger();
        Map<Integer, Integer> seen = new ConcurrentHashMap<>();
        List<Long> nanos = new ArrayList<>();
        Instant from = Instant.now();
        long batch = System.nanoTime();
        try (ExecutorService pool = Executors.newFixedThreadPool(CLIENTS)) {
            List<Future<List<Long>>> work = new ArrayList<>();
            for (Request request : requests) {
                work.add(pool.submit(() -> {
                    List<Long> mine = new ArrayList<>();
                    for (int n = next.getAndIncrement(); n < REQUESTS; n = next.getAndIncrement()) {
                        long started = System.nanoTime();
                        int status = request.send(n);
                        mine.add(System.nanoTime() - started);
                        seen.merge(status, 1, Integer::sum);
                    }
                    return mine;
                }));
            }
            for (Future<List<Long>> part : work) {
                nanos.addAll(part.get());
            }
        }
        window = new Instant[] {from, Instant.now()};
        System.out.printf("throughput: %.0f requests/s%n", REQUESTS / ((System.nanoTime() - batch) / 1e9));
        seen.forEach((status, count) -> statuses.merge(status, count, Integer::sum));
        return nanos;
    }

    private static long importRows(int rows, int stored, Map<Integer, Integer> statuses) throws Exception {
        Path runtime = freshData(1, 1, stored, false);
        StringBuilder csv = new StringBuilder("student_number,full_name,email\n");
        for (int i = 0; i < rows; i++) {
            csv.append("n").append(i).append(",Person Number ").append(i)
                    .append(",n").append(i).append("@example.test\n");
        }
        try (Server server = Server.jar(runtime)) {
            Browser admin = signIn(server.port);
            String token = admin.token();
            long started = System.nanoTime();
            var response = admin.uploadRaw("/admin/import", token, csv.toString());
            long elapsed = System.nanoTime() - started;
            String expected = "Imported " + rows + (rows == 1 ? " student." : " students.");
            if (response.statusCode() != 303 || !admin.get("/admin/import").body().contains(expected)) {
                throw new IllegalStateException("import failed with " + response.statusCode());
            }
            statuses.merge(response.statusCode(), 1, Integer::sum);
            return elapsed;
        }
    }

    /** From launching the run script to the first 200 from the sign-in page. */
    private static long startToFirstPage(Map<Integer, Integer> statuses) throws Exception {
        boolean windows = System.getProperty("os.name").startsWith("Windows");
        ProcessBuilder script = windows
                ? new ProcessBuilder("cmd", "/c", Path.of("run.bat").toAbsolutePath().toString())
                : new ProcessBuilder("./run.sh");
        long started = System.nanoTime();
        Server server = Server.start(script, null);
        try {
            statuses.merge(200, 1, Integer::sum);
            return System.nanoTime() - started;
        } finally {
            server.close();
        }
    }

    private static Browser signIn(int port) throws IOException, InterruptedException {
        Browser admin = new Browser(port);
        int status = admin.signIn("admin", PASSWORD).statusCode();
        if (status != 303) {
            throw new IllegalStateException("sign-in failed with " + status);
        }
        return admin;
    }

    /**
     * An H2 file as setup lays it out: an admin, one course per open section and the students. With
     * {@code history}, each student has passing grades from an earlier term and the open courses require them.
     */
    private static Path freshData(int sections, int capacity, int students, boolean history)
            throws IOException, SQLException {
        Path runtime = WORK.resolve("data-" + System.nanoTime());
        Files.createDirectories(runtime.resolve("data"));
        String url = "jdbc:h2:file:" + runtime.resolve("data").resolve("sms").toString().replace('\\', '/')
                + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE";
        try (Database db = Database.open(url, "sa", "", 1, 30_000);
                Connection c = db.dataSource().getConnection();
                Statement s = c.createStatement()) {
            Schema.createTables(c);
            try (PreparedStatement admin = c.prepareStatement(
                    "INSERT INTO app_user (username, password_hash, role) VALUES ('admin', ?, 'ADMIN')")) {
                admin.setString(1, new PasswordHasher(PasswordHasher.DEFAULT_ITERATIONS).hash(PASSWORD));
                admin.executeUpdate();
            }
            s.executeUpdate("INSERT INTO term (code, starts_on, enrolment_open) VALUES ('T', '2017-01-09', TRUE)");
            for (int i = 1; i <= sections; i++) {
                s.executeUpdate("INSERT INTO course (code, title, credits) VALUES ('C" + i + "', 'Course', 3)");
                s.executeUpdate("INSERT INTO section (course_id, term_id, section_no, instructor_id, capacity, seats_taken)"
                        + " VALUES (" + i + ", 1, 1, 1, " + capacity + ", 0)");
            }
            for (int i = 1; i <= students; i++) {
                s.addBatch("INSERT INTO student (student_number, full_name, email) VALUES ('b" + i
                        + "', 'Student', 'b" + i + "@example.test')");
                if (i % 1000 == 0 || i == students) {
                    s.executeBatch();
                }
            }
            if (history) {
                addHistory(s, sections, students);
            }
            Schema.markComplete(c);
            c.commit();
        }
        return runtime;
    }

    /** Open sections and courses have ids from 1; the passed courses and their sections follow them. */
    private static void addHistory(Statement s, int sections, int students) throws SQLException {
        s.executeUpdate("INSERT INTO term (code, starts_on, enrolment_open) VALUES ('P', '2016-09-05', FALSE)");
        for (int p = 0; p < PASSED_COURSES; p++) {
            int id = sections + p + 1;
            s.executeUpdate("INSERT INTO course (code, title, credits) VALUES ('P" + p + "', 'Passed', 3)");
            s.executeUpdate("INSERT INTO section (course_id, term_id, section_no, instructor_id, capacity,"
                    + " seats_taken) VALUES (" + id + ", 2, 1, 1, " + students + ", " + students + ")");
            s.executeUpdate("INSERT INTO enrolment (student_id, section_id, status, grade) SELECT id, " + id
                    + ", 'ENROLLED', 'B' FROM student");
        }
        for (int i = 1; i <= sections; i++) {
            for (int p = 0; p < 2; p++) {
                s.executeUpdate("INSERT INTO prerequisite (course_id, required_course_id, min_points) VALUES ("
                        + i + ", " + (sections + (i + p) % PASSED_COURSES + 1) + ", 2.0)");
            }
        }
    }

    /** A started app, stopped with everything it spawned. */
    private static final class Server implements AutoCloseable {
        private final Process process;
        private final Path runtime;
        final int port;

        private Server(Process process, Path runtime, int port) {
            this.process = process;
            this.runtime = runtime;
            this.port = port;
        }

        static Server jar(Path runtime) throws Exception {
            String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
            List<String> command = new ArrayList<>(List.of(java, "-Xmx512m"));
            if (POOL != null) {
                command.add("-Dsms.poolSize=" + POOL);
            }
            if (FLIGHT_RECORDER) {
                StringBuilder recording = new StringBuilder("-XX:StartFlightRecording=name=bench,maxsize=1g");
                for (String event : new String[] {"ThreadPark", "JavaMonitorEnter", "JavaMonitorWait",
                    "FileWrite", "FileForce"}) {
                    recording.append(",jdk.").append(event).append("#enabled=true,jdk.").append(event)
                            .append("#threshold=0ms");
                }
                command.add("-XX:FlightRecorderOptions=stackdepth=192");
                command.add(recording.toString());
            }
            command.addAll(List.of("-jar", "target/sms.jar", "serve"));
            ProcessBuilder builder = new ProcessBuilder(command);
            builder.environment().put("SMS_RUNTIME_DIR", runtime.toString());
            return start(builder, runtime);
        }

        static Server start(ProcessBuilder builder, Path runtime) throws Exception {
            int port;
            try (ServerSocket free = new ServerSocket(0)) {
                port = free.getLocalPort();
            }
            builder.environment().keySet().removeIf(name -> name.startsWith("SMS_DB_"));
            builder.environment().put("PORT", String.valueOf(port));
            builder.redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD);
            Server server = new Server(builder.start(), runtime, port);
            long deadline = System.nanoTime() + Duration.ofSeconds(60).toNanos();
            while (System.nanoTime() < deadline && server.process.isAlive()) {
                try {
                    if (new Browser(port).get("/login").statusCode() == 200) {
                        return server;
                    }
                } catch (IOException e) {
                    Thread.sleep(20);
                }
            }
            server.close();
            throw new IllegalStateException("the app did not start");
        }

        Path dumpRecording() throws IOException, InterruptedException {
            Path file = WORK.resolve("waits-" + System.nanoTime() + ".jfr");
            String jcmd = Path.of(System.getProperty("java.home"), "bin", "jcmd").toString();
            Process dump = new ProcessBuilder(jcmd, String.valueOf(process.pid()), "JFR.dump", "name=bench",
                    "filename=" + file).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
            if (dump.waitFor() != 0) {
                throw new IllegalStateException("could not dump the flight recording");
            }
            return file;
        }

        @Override
        public void close() throws IOException {
            List<ProcessHandle> all = Stream.concat(process.descendants(), Stream.of(process.toHandle())).toList();
            all.forEach(ProcessHandle::destroyForcibly);
            all.forEach(p -> p.onExit().join());
            if (runtime != null) {
                try (Stream<Path> files = Files.walk(runtime)) {
                    for (Path file : files.sorted(Comparator.reverseOrder()).toList()) {
                        Files.delete(file);
                    }
                }
            }
        }
    }
}

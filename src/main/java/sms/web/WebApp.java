package sms.web;

import gg.jte.ContentType;
import gg.jte.TemplateEngine;
import io.javalin.Javalin;
import io.javalin.config.SizeUnit;
import io.javalin.http.Context;
import io.javalin.http.HandlerType;
import io.javalin.http.HttpResponseException;
import io.javalin.http.HttpStatus;
import io.javalin.http.UploadedFile;
import io.javalin.rendering.template.JavalinJte;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.sql.SQLException;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import sms.db.Database;
import sms.db.DatabaseException;
import sms.db.RetryLaterException;
import sms.domain.Actor;
import sms.domain.Refusal;
import sms.domain.Role;
import sms.service.AuditService;
import sms.service.AuthService;
import sms.service.CatalogueService;
import sms.service.EnrolmentService;
import sms.service.GradeService;
import sms.service.ImportService;
import sms.service.PasswordHasher;
import sms.service.RosterService;
import sms.service.TranscriptService;

public final class WebApp {
    private static final Logger LOG = LoggerFactory.getLogger(WebApp.class);
    private static final String ACTOR = "actor";
    /** The signed-in account's name as it is stored. */
    private static final String USERNAME = "username";
    /** A message for the next page this session opens. */
    private static final String FLASH = "flash";
    private static final String STYLESHEET = "/style.css";
    /** Where an error page leads back to, when that is not the section list. */
    private static final String BACK = "back";
    /** A session ends after this long without a request. */
    static final Duration IDLE_TIMEOUT = Duration.ofMinutes(30);
    private static final String IMPORT_PATH = "/admin/import";
    /** The largest upload plus room for the multipart headers and the token. */
    private static final int MAX_UPLOAD_REQUEST = ImportService.MAX_BYTES + 64 * 1024;

    private final AuthService auth;
    private final CatalogueService catalogue;
    private final EnrolmentService enrolments;
    private final RosterService rosters;
    private final GradeService grades;
    private final TranscriptService transcripts;
    private final ImportService imports;
    private final AuditService audit;

    private WebApp(Database db, PasswordHasher hasher) {
        this.auth = new AuthService(db.tx(), hasher);
        this.catalogue = new CatalogueService(db.tx());
        this.enrolments = new EnrolmentService(db.tx());
        this.rosters = new RosterService(db.tx());
        this.grades = new GradeService(db.tx());
        this.transcripts = new TranscriptService(db.tx());
        this.imports = new ImportService(db.tx());
        this.audit = new AuditService(db.tx());
    }

    /** Starts the server on 127.0.0.1. Port 0 picks a free port. */
    public static Javalin start(Database db, PasswordHasher hasher, int port) {
        return start(db, hasher, port, new java.util.ArrayList<>());
    }

    static Javalin start(Database db, PasswordHasher hasher, int port, java.util.List<Routes.Declared> declared) {
        return start(db, hasher, port, declared, IDLE_TIMEOUT);
    }

    static Javalin start(Database db, PasswordHasher hasher, int port, java.util.List<Routes.Declared> declared,
            Duration idleTimeout) {
        WebApp web = new WebApp(db, hasher);
        return Javalin.create(config -> {
            config.jetty.host = "127.0.0.1";
            config.jetty.port = port;
            config.startup.showJavalinBanner = false;
            config.jetty.modifyHttpConfiguration(SecurityHeaders::addTo);
            config.jetty.modifyServer(SecurityHeaders::addTo);
            // Bounded, and held in memory so an upload never touches the disk.
            config.jetty.multipartConfig.maxTotalRequestSize(MAX_UPLOAD_REQUEST, SizeUnit.BYTES);
            config.jetty.multipartConfig.maxInMemoryFileSize(MAX_UPLOAD_REQUEST, SizeUnit.BYTES);
            config.fileRenderer(new JavalinJte(TemplateEngine.createPrecompiled(ContentType.Html)));
            config.jetty.modifyServletContextHandler(handler -> {
                var cookie = handler.getSessionHandler().getSessionCookieConfig();
                cookie.setHttpOnly(true);
                cookie.setAttribute("SameSite", "Strict");
                handler.getSessionHandler().setMaxInactiveInterval(Math.toIntExact(idleTimeout.toSeconds()));
            });
            config.routes.before(HostCheck::check);
            config.routes.before(WebApp::keepSignedInPagesOutOfCaches);
            config.routes.beforeMatched(web::authorise);
            config.routes.exception(Refusal.class, web::refused);
            config.routes.exception(RetryLaterException.class, WebApp::unavailable);
            config.routes.exception(Exception.class, WebApp::unexpected);
            config.routes.exception(HttpResponseException.class, WebApp::httpError);
            // Jetty reports a multipart body it cannot read, or one over the limit, this way.
            config.routes.exception(ServletException.class, WebApp::unreadableUpload);
            web.register(new Routes(config.routes, declared));
        }).start();
    }

    private void register(Routes routes) {
        Access[] signedIn = {Access.ADMIN, Access.INSTRUCTOR, Access.STUDENT};
        byte[] css = stylesheet();
        routes.get(STYLESHEET, ctx -> ctx.contentType("text/css; charset=utf-8").result(css), Access.PUBLIC);
        routes.get("/", ctx -> ctx.redirect("/sections", HttpStatus.SEE_OTHER), signedIn);
        routes.get("/login", ctx -> loginPage(ctx, ""), Access.PUBLIC);
        routes.post("/login", this::login, Access.PUBLIC);
        routes.post("/logout", this::logout, signedIn);
        routes.get("/sections", this::sections, signedIn);
        routes.post("/sections/{id}/enrol", this::enrol, Access.STUDENT, Access.ADMIN);
        routes.post("/enrolments/{id}/drop", this::drop, Access.STUDENT, Access.ADMIN);
        routes.post("/sections/{id}/capacity", this::capacity, Access.ADMIN);
        routes.get("/sections/{id}/roster", this::roster, Access.INSTRUCTOR, Access.ADMIN);
        routes.post("/enrolments/{id}/grade", this::grade, Access.INSTRUCTOR);
        routes.get("/students/{id}/transcript", this::transcript, Access.STUDENT, Access.ADMIN);
        routes.get("/admin/audit", this::auditLog, Access.ADMIN);
        routes.get("/admin/students", this::lookup, Access.ADMIN);
        routes.get(IMPORT_PATH, ctx -> importPage(ctx, List.of()), Access.ADMIN);
        routes.post(IMPORT_PATH, this::upload, Access.ADMIN);
    }

    private void authorise(Context ctx) {
        Set<?> roles = ctx.routeRoles();
        Actor actor = ctx.sessionAttribute(ACTOR);
        if (!roles.contains(Access.PUBLIC)) {
            if (actor == null) {
                ctx.redirect("/login", HttpStatus.SEE_OTHER);
                ctx.skipRemainingHandlers();
                return;
            }
            if (!roles.contains(Access.valueOf(actor.role().name()))) {
                deny(ctx, actor, "ACCESS", "Your role may not do this.");
                return;
            }
        }
        // Checked before the body is read; Jetty enforces the same limit when no length is declared.
        if (ctx.path().equals(IMPORT_PATH) && ctx.req().getContentLengthLong() > MAX_UPLOAD_REQUEST) {
            error(ctx, HttpStatus.CONTENT_TOO_LARGE, "TOO_LARGE", "The file is larger than 1 MB.");
            ctx.skipRemainingHandlers();
            return;
        }
        if (ctx.method() == HandlerType.POST && !Csrf.matches(ctx)) {
            deny(ctx, actor, "CSRF", "This form has expired. Reload the page and try again.");
        }
    }

    private void deny(Context ctx, Actor actor, String action, String message) {
        audit.refused(actor == null ? null : actor.userId(), action, ctx.method() + " " + ctx.path());
        error(ctx, HttpStatus.FORBIDDEN, "FORBIDDEN", message);
        ctx.skipRemainingHandlers();
    }

    private static byte[] stylesheet() {
        try (InputStream in = WebApp.class.getResourceAsStream(STYLESHEET)) {
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** A page with the shared header. The waiting message is shown here and then forgotten. */
    private static void page(Context ctx, String template, Map<String, Object> model) {
        String message = ctx.sessionAttribute(FLASH);
        ctx.sessionAttribute(FLASH, null);
        render(ctx, template, model, new Chrome(ctx.sessionAttribute(ACTOR), ctx.sessionAttribute(USERNAME),
                Csrf.token(ctx), message));
    }

    private static void render(Context ctx, String template, Map<String, Object> model, Chrome chrome) {
        Map<String, Object> all = new HashMap<>(model);
        all.put("page", chrome);
        ctx.render(template, all);
    }

    /** Redirects and leaves {@code message} for the page that follows. */
    private static void done(Context ctx, String path, String message) {
        ctx.sessionAttribute(FLASH, message);
        ctx.redirect(path, HttpStatus.SEE_OTHER);
    }

    private void loginPage(Context ctx, String error) {
        // Signed out as far as this page is concerned, so it never takes a waiting message.
        render(ctx, "login.jte", Map.of("error", error), new Chrome(null, null, Csrf.token(ctx), null));
    }

    private void roster(Context ctx) {
        page(ctx, "roster.jte", Map.of("roster",
                rosters.roster(ctx.sessionAttribute(ACTOR), number(ctx.pathParam("id")))));
    }

    private void grade(Context ctx) {
        // The form names its section only so that a refusal can link back to the roster.
        String section = param(ctx, "sectionId");
        if (section.matches("\\d{1,18}")) {
            ctx.attribute(BACK, "/sections/" + section + "/roster");
        }
        GradeService.Graded graded = grades.setGrade(ctx.sessionAttribute(ACTOR), number(ctx.pathParam("id")),
                param(ctx, "grade"), param(ctx, "expectedGrade"));
        done(ctx, "/sections/" + graded.section().id() + "/roster", Messages.graded(graded));
    }

    private void transcript(Context ctx) {
        page(ctx, "transcript.jte", Map.of("transcript",
                transcripts.transcript(ctx.sessionAttribute(ACTOR), number(ctx.pathParam("id")))));
    }

    private void lookup(Context ctx) {
        String query = ctx.queryParam("number");
        Map<String, Object> model = new HashMap<>();
        model.put("query", query == null ? "" : query.strip());
        model.put("student", null);
        model.put("problem", null);
        if (query != null) {
            try {
                model.put("student", catalogue.student(ctx.sessionAttribute(ACTOR), query));
            } catch (Refusal refusal) {
                ctx.status(status(refusal));
                model.put("problem", refusal.getMessage());
            }
        }
        page(ctx, "students.jte", model);
    }

    private void importPage(Context ctx, List<ImportService.RowError> errors) {
        page(ctx, "import.jte", Map.of("errors", errors));
    }

    private void upload(Context ctx) {
        UploadedFile file = ctx.uploadedFile("file");
        if (file == null) {
            throw new Refusal(Refusal.Code.INVALID, "Choose a CSV file to import.");
        }
        ImportService.Result result = imports.importStudents(ctx.sessionAttribute(ACTOR), bytes(file));
        if (result.errors().isEmpty()) {
            done(ctx, IMPORT_PATH, Messages.imported(result.imported()));
        } else {
            ctx.status(HttpStatus.UNPROCESSABLE_CONTENT);
            importPage(ctx, result.errors());
        }
    }

    /** One byte past the limit is enough for the service to refuse the file. */
    private static byte[] bytes(UploadedFile file) {
        try (InputStream in = file.content()) {
            return in.readNBytes(ImportService.MAX_BYTES + 1);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void auditLog(Context ctx) {
        String page = ctx.queryParam("page");
        page(ctx, "audit.jte", Map.of("log", audit.page(ctx.sessionAttribute(ACTOR),
                page == null ? 1 : toInt(number(page)))));
    }

    private void login(Context ctx) {
        String username = param(ctx, "username");
        auth.authenticate(username, param(ctx, "password")).ifPresentOrElse(account -> {
            // A new session at login: a planted id cannot be reused, and nothing a previous user of this
            // browser left behind, such as an unread message, carries over.
            ctx.req().getSession().invalidate();
            ctx.req().getSession(true);
            Csrf.renew(ctx);
            ctx.sessionAttribute(ACTOR, account.actor());
            ctx.sessionAttribute(USERNAME, account.username());
            ctx.redirect("/sections", HttpStatus.SEE_OTHER);
        }, () -> {
            ctx.status(HttpStatus.UNAUTHORIZED);
            loginPage(ctx, "Wrong username or password.");
        });
    }

    private void logout(Context ctx) {
        ctx.req().getSession().invalidate();
        ctx.redirect("/login", HttpStatus.SEE_OTHER);
    }

    private void sections(Context ctx) {
        Actor actor = ctx.sessionAttribute(ACTOR);
        var search = sms.service.SectionSearch.apply(actor, catalogue.sections(actor),
                ctx.queryParam("q"), ctx.queryParam("view"));
        page(ctx, "sections.jte", Map.of("search", search, "sections", search.rows(),
                "prerequisites", catalogue.prerequisites()));
    }

    private void enrol(Context ctx) {
        Actor actor = ctx.sessionAttribute(ACTOR);
        long sectionId = number(ctx.pathParam("id"));
        EnrolmentService.Enrolment enrolment = actor.role() == Role.STUDENT
                ? enrolments.enrol(actor, actor.studentId(), sectionId)
                : enrolments.enrolByNumber(actor, param(ctx, "studentNumber").strip(), sectionId);
        done(ctx, "/sections", Messages.enrolled(actor, enrolment));
    }

    private void drop(Context ctx) {
        Actor actor = ctx.sessionAttribute(ACTOR);
        done(ctx, "/sections", Messages.dropped(actor, enrolments.drop(actor, number(ctx.pathParam("id")))));
    }

    private void capacity(Context ctx) {
        int capacity = toInt(number(param(ctx, "capacity")));
        done(ctx, "/sections", Messages.capacity(
                enrolments.setCapacity(ctx.sessionAttribute(ACTOR), number(ctx.pathParam("id")), capacity)));
    }

    private static int toInt(long value) {
        try {
            return Math.toIntExact(value);
        } catch (ArithmeticException e) {
            throw new Refusal(Refusal.Code.INVALID, "That number is too large.");
        }
    }

    private static void keepSignedInPagesOutOfCaches(Context ctx) {
        if (ctx.path().equals(STYLESHEET)) {
            return;
        }
        HttpSession session = ctx.req().getSession(false);
        if (session != null && session.getAttribute(ACTOR) != null) {
            ctx.header("Cache-Control", "no-store");
        }
    }

    private static void unavailable(RetryLaterException e, Context ctx) {
        LOG.warn("503 code={} attempt={} sqlState={} route={}", e.code(), e.attempt(), e.sqlState(), route(ctx));
        error(ctx, HttpStatus.SERVICE_UNAVAILABLE, e.code(), e.getMessage());
    }

    /** Logs where the failure happened but not its message, which can quote stored values. */
    private static void unexpected(Exception e, Context ctx) {
        SQLException sql = e instanceof DatabaseException && e.getCause() instanceof SQLException cause
                ? cause : null;
        Throwable trace = new Throwable(e.getClass().getName() + " (message withheld)");
        trace.setStackTrace((sql == null ? e : sql).getStackTrace());
        LOG.error("500 type={} sqlState={} errorCode={} route={}", e.getClass().getSimpleName(),
                sql == null ? null : sql.getSQLState(), sql == null ? null : sql.getErrorCode(), route(ctx), trace);
        error(ctx, HttpStatus.INTERNAL_SERVER_ERROR, "ERROR",
                "Something went wrong on our side. Check the list before trying again.");
    }

    private static void httpError(HttpResponseException e, Context ctx) {
        HttpStatus status = HttpStatus.forStatus(e.getStatus());
        error(ctx, status, status == HttpStatus.NOT_FOUND ? "NOT_FOUND" : "INVALID",
                status == HttpStatus.NOT_FOUND ? "There is no page at this address." : "That request was not accepted.");
    }

    /** The route's pattern, so that ids and anything typed into the address stay out of the log. */
    private static String route(Context ctx) {
        return ctx.method() + " " + ctx.endpoint().path;
    }

    private static void unreadableUpload(ServletException e, Context ctx) {
        for (Throwable cause = e; cause != null; cause = cause.getCause()) {
            // The servlet contract for reading the parts of a request over its size limit.
            if (cause instanceof IllegalStateException) {
                error(ctx, HttpStatus.CONTENT_TOO_LARGE, "TOO_LARGE", "The file is larger than 1 MB.");
                return;
            }
        }
        error(ctx, HttpStatus.BAD_REQUEST, "INVALID", "The upload could not be read.");
    }

    private void refused(Refusal refusal, Context ctx) {
        error(ctx, status(refusal), refusal.code().name(), refusal.getMessage());
    }

    private static HttpStatus status(Refusal refusal) {
        return switch (refusal.code()) {
            case FULL, CLOSED, DUPLICATE_COURSE, GRADED, BELOW_SEATS, STALE -> HttpStatus.CONFLICT;
            case PREREQUISITE, INVALID -> HttpStatus.UNPROCESSABLE_CONTENT;
            case TOO_LARGE -> HttpStatus.CONTENT_TOO_LARGE;
            case NOT_FOUND -> HttpStatus.NOT_FOUND;
            case FORBIDDEN -> HttpStatus.FORBIDDEN;
        };
    }

    /** Never touches the database, so it can report that the database is the problem. */
    private static void error(Context ctx, HttpStatus status, String code, String message) {
        ctx.status(status);
        HttpSession session = ctx.req().getSession(false);
        Actor actor = session == null ? null : (Actor) session.getAttribute(ACTOR);
        String back = ctx.attribute(BACK);
        render(ctx, "error.jte", Map.of("heading", Messages.heading(code), "code", code, "message", message,
                "back", back == null ? "" : back),
                new Chrome(actor, actor == null ? null : (String) session.getAttribute(USERNAME),
                        actor == null ? "" : Csrf.token(ctx), null));
    }

    private static String param(Context ctx, String name) {
        String value = ctx.formParam(name);
        return value == null ? "" : value;
    }

    private static long number(String text) {
        try {
            return Long.parseLong(text.trim());
        } catch (NumberFormatException e) {
            throw new Refusal(Refusal.Code.INVALID, "Expected a whole number.");
        }
    }
}

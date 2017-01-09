# Student Management System specification

Status: approved on 2026-12-27 under the portfolio approval
Tier: S
Folder: `2017/01-student-management-system`. Versions checked 2026-12-27.

## Problem and users

A registrar opens enrolment and many students go for the last seat at the same moment. The system must never sell a seat twice, enrol a student who lacks a prerequisite, or lose the record of who did what.

| Role | Main job |
|---|---|
| ADMIN (registrar) | Import students, set section capacity, enrol or drop any student, read any transcript, read the audit log |
| INSTRUCTOR | See the roster of their own sections, enter and correct grades there |
| STUDENT | Browse sections, enrol, drop, read their own transcript |

## Scope

**In:** enrolment with prerequisites and capacity, grades and GPA, transcripts, role-based access, audit log, CSV import of students with row errors.

| Out | Reason |
|---|---|
| Waitlists, timetable clashes, credit limits, fees, attendance | Not in the approved features |
| Creating courses, terms, sections or prerequisites in the UI | Seeded. Section capacity is the only editable catalogue field, because it interacts with locking |
| JSON API, password reset, account management, login throttling | Local demo on loopback only |
| Grade replacement for repeated courses | Policy differs by school. Every graded attempt counts |
| Sign-in accounts for imported students | An account needs a way to give each person a first password and to reset it. There is no delivery channel here, and writing thousands of passwords to a file would be worse than none. The administrator enrols imported students and reads their transcripts |
| Login throttling | The app answers only on 127.0.0.1 with synthetic people, so a guesser already has the machine. Failed sign-ins are audited. A networked deployment must add throttling before any real user |

## Requirements

| ID | Requirement | Proven by |
|---|---|---|
| R1 | Active enrolments never exceed capacity under concurrent enrol, drop and capacity change | C1, C2, C4, C5 |
| R2 | A student has at most one active enrolment per course and term, even with parallel requests | C3 |
| R3 | Enrolment needs every prerequisite course graded at or above its minimum. In-progress courses do not count. A refusal names the missing courses | `PrerequisiteTest`, C6 |
| R4 | A deadlock or lock timeout is retried as a whole transaction, then fails cleanly with nothing saved | C7, C8 |
| R5 | Only the section's instructor sets a grade. A stale form is rejected, not overwritten | `GradeServiceTest` |
| R6 | GPA = sum(points x credits) / sum(credits), `BigDecimal`, 2 decimals, HALF_UP; "n/a" with no grades | `GpaTest`, hand-computed table |
| R7 | The transcript lists every graded attempt by term, plus in-progress courses, term GPA and cumulative GPA | `TranscriptTest` |
| R8 | Every route declares its roles; users cannot reach another user's records by changing an id | `RouteRoleMatrixTest` walks all routes x roles; `OwnershipTest` |
| R9 | Each successful change writes its audit row in the same transaction. Refused enrolments, failed logins and 403s are also logged | `AuditTest`, including rollback when the audit insert fails |
| R10 | CSV import is all or nothing and reports every bad row with line, column and reason, also when someone else saves one of the students during the import | `CsvImportTest` |
| R11 | Data survives a restart; the app listens on 127.0.0.1 only | `SmokeIT`; `CrashIT` for changes confirmed just before a kill |
| R12 | Works with no network after setup | `verify` uses Maven `-o`; offline start recorded in STATUS.md |
| R13 | Missing MySQL is reported as NOT RUN, never as a pass | `MySqlStatusTest`; summary line in `verify full` |

## Architecture

```mermaid
flowchart LR
  B[Browser] -->|HTML forms, 127.0.0.1| W[web: routes, roles, CSRF, jte]
  W --> S[service: enrolment, grades, transcript, import]
  S --> T[Tx: isolation, retry]
  S --> D[domain: GPA, prerequisite rules]
  S --> R[repo: SQL via JDBC]
  T --> P[HikariCP]
  R --> P
  P --> H[(H2 file, lite)]
  P --> M[(MySQL 8.4, full)]
```

- One process and one Maven module. Packages `web`, `service`, `domain`, `repo`, `db`.
- `domain` has no I/O. `repo` never opens or commits a transaction. Only `db.Tx` does, in request handling, startup and seeding alike (`TransactionOwnershipTest`).
- Both engines share one schema file and one set of SQL. Only the URL, session settings and error classification differ, in `db.Dialect`.
- Packaged as a thin jar plus `target/lib`, not a fat jar, so third-party jars and their licenses stay separate.

## Data model

| Table | Columns and constraints |
|---|---|
| `app_user` | id, username, username_key (generated, lower case) UNIQUE, password_hash, role, student_id NULL FK |
| `student` | id, student_number, full_name, email, student_number_key and email_key (generated, lower case) UNIQUE. A number typed into a form matches without regard to letter case and nothing else, on both engines (`EnrolmentRules`) |
| `course` | id, code UNIQUE, title, credits CHECK > 0 |
| `prerequisite` | (course_id, required_course_id) PK, min_points DECIMAL(2,1) |
| `term` | id, code UNIQUE, starts_on, enrolment_open |
| `section` | id, course_id, term_id, section_no, instructor_id, capacity, seats_taken, UNIQUE (course_id, term_id, section_no), CHECK (0 <= seats_taken AND seats_taken <= capacity) |
| `enrolment` | id, student_id, section_id, status ENROLLED or DROPPED, grade NULL, UNIQUE (student_id, section_id) |
| `audit_log` | id, at_utc, actor_id NULL, action, entity, entity_id, outcome, detail |
| `schema_version` | version, now 3. The app refuses to start on a mismatch. Older data is not converted: delete the demo database and run `setup` (`CrashIT`, `MySqlCrashIT`) |

A section is known by its code, the course code and its number within the term, such as CS101-02. The code and the instructor are shown in the section list and on the roster; the code appears in the transcript, messages, control labels, page titles and audit entries (`SectionCodeTest`).

Usernames, student numbers and email addresses are unique and matched without regard to letter case, the same on H2 and MySQL. Nothing else is ignored: MySQL's collation would also ignore accents, so the app compares the key it gets back.

- Re-enrolling after a drop reuses the same `enrolment` row. A graded enrolment cannot be dropped.
- Grades: A 4.0, A- 3.7, B+ 3.3, B 3.0, B- 2.7, C+ 2.3, C 2.0, C- 1.7, D 1.0, F 0.
- Lowering a grade later does not cancel an enrolment that relied on it.

## API or UI contracts

HTML only. A successful POST answers 303 to a page. Every POST needs a session CSRF token.

The section list shows what each course requires, and shows a student "Full" instead of an Enrol button on a full section. Every signed-in page says who is signed in (`InterfaceTest`).

Every successful enrol, drop, capacity, grade change and import shows, once, on the next page, a message naming what changed. A repeated request says that nothing changed. Error pages have a heading in words, the code as a reference and a link back; unknown addresses and unexpected errors have their own pages. One local stylesheet serves phone and desktop, light and dark, with visible focus.

| Route | Role | Success | Errors |
|---|---|---|---|
| GET, POST `/login`; POST `/logout` | public; any signed-in | 303 | 401, same text for unknown user and wrong password |
| GET `/sections` | any signed-in | 200: code, instructor, prerequisites, seats left | |
| POST `/sections/{id}/enrol` | STUDENT (self), ADMIN (`studentNumber`, looked up on the server) | 303 | 404 unknown number; 409 FULL, CLOSED, DUPLICATE_COURSE; 422 PREREQUISITE or no number; 503 BUSY |
| GET `/admin/students?number=` | ADMIN | 200, one student with a transcript link; no page lists all students | 404 unknown number; 422 |
| GET `/style.css` | public | 200 | |
| POST `/enrolments/{id}/drop` | owner, ADMIN | 303 | 409 GRADED or CLOSED; 503 |
| POST `/sections/{id}/capacity` | ADMIN | 303 | 409 below seats taken; 422 invalid |
| GET `/sections/{id}/roster` | its instructor, ADMIN | 200 | 403 |
| POST `/enrolments/{id}/grade` | its instructor | 303 | 409 stale (`expectedGrade` differs); 422 |
| GET `/students/{id}/transcript` | owner, ADMIN | 200, printable | 403 |
| GET, POST `/admin/import` | ADMIN | 303, then the count once | 400 unreadable upload; 413 too large; 422 with row error table |
| GET `/admin/audit` | ADMIN | 200, newest first, 50 per page | |

- **Idempotency:** enrolling in a section you already hold, or dropping one already dropped, succeeds with no change and no second seat movement.
- **CSV:** UTF-8 (BOM accepted), header `student_number,full_name,email`, at most 1 MB and 5,000 rows. All rows are checked, including duplicates within the file and against the database. Any error means nothing is saved.
  - Student number: 1 to 20 ASCII letters, digits, `.`, `_` or `-`. Email: an ASCII address. Name: at most 200 characters, at least one letter, no control characters (NUL, tab and line breaks included). Duplicates ignore letter case. Blank lines are skipped; a header-only file is an error.
  - One exception to "all rows are checked": after a malformed quote the parser cannot tell where the next row starts. The report then says that this line and the rows after it were not checked.
- **Audit entries:** `student=<number> section=<code> term=<term>` for a change made and for a change refused, a refusal with its reason first and a change with what it changed after (`Audit`). A request turned away before it reaches a rule (wrong role, expired form) records its method and address.
- **Versioning:** none, because there is no external client.

## Concurrency and consistency

**Isolation:** READ COMMITTED, set explicitly on both engines. MySQL's default, REPEATABLE READ, can mix an old snapshot with a locked current row; its manual advises against mixing locking and non-locking reads there [S1].

**Import check:** only the uploaded student numbers and email addresses are looked up, through the unique key indexes, in IN lists of at most 500 keys. The lists are parts of one `UNION ALL` statement, so under READ COMMITTED they are one view of the table. A student saved by someone else after that view makes the insert break a unique key; the whole check then runs again and names the rows.

**One lock order for every write path: student, then section, then enrolment, then audit.**

| Operation | Locks taken |
|---|---|
| Enrol, drop | student row, section row, enrolment row |
| Set or correct a grade | student row, enrolment row |
| Change capacity | section row |

**Enrol transaction**

1. `SELECT ... FROM student WHERE id=? FOR UPDATE`. Serialises all changes for one student (R2, R3).
2. `SELECT ... FROM section WHERE id=? FOR UPDATE`. Serialises the seat count (R1).
3. Check: already enrolled, term open, same course this term, prerequisites, `seats_taken < capacity`.
4. `UPDATE section SET seats_taken = seats_taken + 1`; insert or reactivate the enrolment; insert the audit row; commit.

The CHECK on `seats_taken` is the second barrier if application code is wrong.

| | H2 2.6 (lite) | MySQL 8.4 InnoDB (full) |
|---|---|---|
| `FOR UPDATE` by primary key | Locks the row, then reads and tests it again [S2] | Exclusive record lock on that index record, no gap lock [S3] |
| Foreign keys | Lock behaviour not confirmed; C tests cover the outcome | Child insert takes a shared lock on the parent [S3], so the section is locked exclusively before the insert |
| Lock wait limit | `LOCK_TIMEOUT=2000` ms | `innodb_lock_wait_timeout=2` per session |
| Deadlock signal | SQLSTATE 40001, transaction rolled back [S4] | Error 1213, SQLSTATE 40001, transaction rolled back [S5] |
| Lock timeout signal | Error 50200 [S4] | Error 1205, only the statement is rolled back [S5] |

**Retry (`Tx`)**
- Retries only the four signals above. It always calls `rollback()` first, because a MySQL 1205 leaves the transaction open.
- Runs the whole unit again, including all reads and checks. At most 4 attempts, random backoff up to 20, 40, then 80 ms, and no new attempt after 5 s. Then 503 BUSY.
- A connection lost during commit has an unknown outcome and is not retried. The page asks the user to check. Repeating the request is safe.
- Each retry logs one warning with the attempt, SQLState and error code. Each 503 logs one with its code (BUSY, UNAVAILABLE, UNKNOWN), attempt, SQLState and route pattern. A 500 logs the exception type, SQLState and stack without the message. Logs hold no names, numbers, addresses or typed values.

**Tests that prove it.** All run on H2; the same classes run on MySQL when it is available. Threads start on a barrier, seeds are fixed, and the pool is 32 so that requests really overlap. After each test, active rows are recounted and must equal `seats_taken`.

| ID | Test | Must hold |
|---|---|---|
| C1 | 32 students, 1 seat, 100 rounds | Exactly 1 success and 31 FULL each round |
| C2 | 200 students, 30 seats | Exactly 30 enrolled |
| C3 | One student, two sections of one course, in parallel, 100 rounds | Exactly 1 active enrolment |
| C4 | Seeded mix of enrol, drop and capacity change | 0 <= active rows <= capacity; count matches |
| C5 | **Control:** test-only code that reads seats without a lock, waits on a barrier, writes an absolute count, then inserts | It *does* oversell. If it does not, the harness proves nothing and the build fails |
| C6 | Enrol while the prerequisite grade is lowered | Result matches one of the two serial orders |
| C7 | Two transactions lock two rows in opposite order | The engine reports a deadlock, `Tx` retries, both finish |
| C8 | Injected failure on every attempt; separately, a lock held past the limit | 503, no enrolment, seat or success audit row; connection reusable |

C5 updates the section before inserting. With the reverse order, MySQL's shared foreign key locks would cause a deadlock and hide the oversell.

## Failure modes

| Failure | Detection | Behaviour | Test |
|---|---|---|---|
| Deadlock or lock timeout | Error codes above | Retry, then 503 | C7, C8 |
| Pool exhausted | Hikari timeout, 3 s | 503, nothing saved | `TxTest.anExhaustedPoolIsUnavailableNotAServerError` |
| Database down (full) | Connection error | 503; recovers without restart | `MySqlOutageIT`, needs `MYSQL_TEST_URL`; it cuts the connections with a loopback proxy |
| Database stops answering (full) | MySQL connect timeout 3 s and socket timeout 10 s, set in code, whatever the URL says | 503 within those limits; recovers without restart | `MySqlOutageIT`; the proxy takes what is sent and answers nothing |
| Process killed mid-transaction | Restart | Uncommitted work absent, invariants hold | `CrashIT`, `MySqlCrashIT`: kill while changes await their answers, then recount every section before and after the restart |
| Second copy started on the same lite data | H2 file lock | Clear message, exit 1 | `SmokeIT` |
| Port in use | Bind error | Names the port and the `PORT` setting, exit 1 | `SmokeIT` |
| Schema mismatch | `schema_version` | Refuses to start, data untouched | `SchemaVersionTest` |
| Malformed or oversized CSV | Parser, limits | 422 or 413, nothing saved | `CsvImportTest` |
| JDK missing or not 21 | `setup` and `run` check | Prints the install command, exit 1 | Manual, recorded in STATUS.md |
| `setup` or `verify full` while the app runs from the folder | The jar is held open | Says to stop the app, changes nothing, exit 1 | `NotRunningIT` |
| Logins file cannot be written | Write before any data is created | Says so, exit 1; running `setup` again works | `SmokeIT` |
| Data folder path contains `;` (H2 reads it as a setting) | Checked at start | Says so and names `SMS_RUNTIME_DIR`, exit 1 | `SmokeIT` |
| App folder path contains `;` (Java and Maven read it as a list separator) | `setup` and `verify` check | Says to move the app, exit 1 | `NotRunningIT` |

## Security and privacy

- Passwords: PBKDF2-HMAC-SHA256, 600,000 iterations, 16-byte random salt, from the JDK. The stored string includes the iteration count.
- `setup` generates demo passwords with `SecureRandom`, writes them to `.runtime/demo-logins.txt` (git-ignored) and prints that path, not the passwords. MySQL passwords go to `.env`, also ignored.
- Session: a new session at login, so nothing a previous user left in it carries over; HttpOnly, SameSite=Strict, in memory only, ended after 30 minutes without a request. `Secure` is off because the app is plain HTTP on loopback.
- Every page sent to a signed-in user carries `Cache-Control: no-store`.
- Every response carries `Content-Security-Policy` (`default-src 'none'; style-src 'self'; form-action 'self'; base-uri 'none'; frame-ancestors 'none'`), `X-Frame-Options: DENY`, `X-Content-Type-Options: nosniff` and `Referrer-Policy: no-referrer`, error pages, the stylesheet and requests Jetty itself turns away included (`SecurityHeadersTest`).
- A failed sign-in records the typed username only when it names an account: otherwise it may be a password typed in the wrong box (`AuthRules`).
- Sign-in ignores the letter case of the username and nothing else.
- Requests whose Host is not `127.0.0.1` or `localhost` on the app's port get 400, which blocks DNS rebinding.
- Default deny: a route with no role fails at startup. SQL uses bound parameters only. jte escapes output; a test stores `<script>` as a name.
- The app has no path that edits audit rows. Someone with direct database access still can, so the log is not tamper-proof.
- All people are synthetic, with `@example.test` addresses.

## Profiles

| | Lite (default) | Full |
|---|---|---|
| Database | H2 file in `.runtime/data`, `MODE=MySQL` | MySQL 8.4.13 in Docker Compose on `127.0.0.1:3307`, pinned by tag and digest |
| Needs | JDK 21 | JDK 21 and Docker |
| Start | `run` | `run full` |

**What lite costs in realism:** H2 shares the SQL but not InnoDB's lock manager, foreign key locks, deadlock victim choice, network or crash recovery.

**Proven on a real MySQL 8.4** (not in Docker; see STATUS.md): R1 to R4 on InnoDB including error 1213 and 1205 handling, the schema and SQL unchanged, `run full` through `SMS_DB_URL`, `MySqlOutageIT` and `MySqlCrashIT`.

**Unproven until Docker is available:**
- `compose.yaml`, `run full` through Docker, and the image pull in `setup`
- The Compose test database in `verify full`
- Data survival in the MySQL volume

No document may claim these work before then.

**Scripts** (`.bat` and `.sh`, same behaviour)

| Command | Does |
|---|---|
| `setup` | Checks JDK 21; fetches Maven and dependencies into `.runtime`; builds and runs all tests once online, so plugins resolved late are cached too; creates and seeds the database if absent; pulls the MySQL image if Docker is present. Never overwrites data |
| `run`, `run full` | Starts offline, prints the URL, stops on Ctrl+C |
| `verify fast` | `mvnw -o test`: unit tests plus C1 to C8 on in-memory H2, under 60 s |
| `verify full` | `mvnw -o verify`: adds H2 file tests, packaging, `SmokeIT`, and MySQL tests when available |

**MySQL reporting**
- The tests use `MYSQL_TEST_URL` if set; otherwise the script starts the Compose test database if Docker responds.
- A test listener writes `target/mysql-status.txt`. The last line of `verify full` is one of:
  - `MYSQL: PASS (<n> tests)`
  - `MYSQL: NOT RUN - no MYSQL_TEST_URL and no Docker. InnoDB behaviour is unproven.`
- NOT RUN keeps exit 0. A missing status file, zero tests run, or a MySQL that is present but failing gives a non-zero exit. `REQUIRE_MYSQL=1` turns NOT RUN into a failure.

## Data plan

Our own generator, seed `20170101`, no external data or license: 200 students, 5 instructors, 1 admin, 12 courses with prerequisite chains, 1 closed graded term, 1 open term, 20 sections. One open section has a single seat left for the demo. Two sample CSV files are included, one valid and one with errors. Data is repeatable; passwords are not.

## Performance targets

Hardware: Windows 11, i5-12500T, 16 GB RAM, `-Xmx512m`, H2 file. These are targets, not results. STATUS.md records p50, p95, p99 and sample size; the raw output is in `docs/benchmarks/`. BENCHMARK.md compares features, not speed. The runs have no warm-up.

| Workload | Metric | Target |
|---|---|---|
| 2,000 enrol requests over HTTP, 50 clients, 20 sections, students with earlier grades and courses with prerequisites | p95 latency | < 250 ms |
| Same, all on one section | p95; 5xx count | < 1 s; 0 |
| Import 5,000 valid rows into 100,000 students | Time | < 5 s |
| `run` to first page | Time | < 5 s |
| `verify fast`, dependencies cached | Time | < 60 s |

## Decisions

| ADR | Options | Decision and consequence |
|---|---|---|
| 1. Seat control | Row locks; optimistic version; conditional UPDATE | **Row locks.** Requests for a hot section queue instead of retrying. A conditional UPDATE protects the seat but not the student rules, which need a lock anyway |
| 2. Seat count | `COUNT(*)`; stored counter | **Counter with CHECK.** The database itself rejects overflow. It can drift, so every C test recounts |
| 3. Schema setup | Flyway; one SQL file and a version check | **One file.** One less dependency. A second schema version would need a migration tool |
| 4. Password hash | Argon2id; PBKDF2 | **PBKDF2 from the JDK.** OWASP prefers Argon2id [S6], which needs another library. The stored format allows a later change |
| 5. MySQL tests | Testcontainers; URL or Compose | **URL or Compose.** Any MySQL 8.4 can be used, not only Docker |
| 6. Pool size | 5, 10, 20, 40 connections | **10.** Measured on H2 (STATUS.md): best tail latency when one section takes every request, within run-to-run noise of 20 when spread; 5 and 40 were worse. Not measured on MySQL |

This app departs from the `java.md` rule against H2 where SQL behaviour matters. The approved table allows it because the same tests also target MySQL.

## Slices

- [x] 1. Tracer: `setup`, seeded H2, login, section list, enrol through the locked path, restart keeps data, all six scripts, `SmokeIT`
- [x] 2. Enrolment core: all rules, drop, capacity, retry, audit rows, C1 to C5, C7, C8, MySQL status line
- [x] 3. Access: route matrix, ownership, CSRF, Host check, audit page
- [x] 4. Grades, GPA and transcript, C6
- [x] 5. CSV import with row errors
- [x] 6. Full profile files, benchmarks, docs, copy-to-new-path check. MySQL runs when an engine is available

## Versions and sources

No known vulnerabilities were listed on OSV.dev on 2026-12-27 for the runtime libraries below, JUnit, or three Jetty 12.1.15 modules (server, http, ee10-servlet). "No policy found" means that I could not confirm an end date.

| Dependency | Version | License | Supported until | Source |
|---|---|---|---|---|
| Java (Temurin) | 21, now 21.0.13.1+2 | GPLv2 with Classpath Exception (`legal/java.base` in the JDK) | At least Sep 2031 | [Adoptium](https://adoptium.net/support) |
| Javalin and `javalin-rendering-jte` | 7.3.0 (Java 17+, Jetty 12.1.15) | Apache-2.0 | No policy found | [docs](https://javalin.io/documentation), [releases](https://github.com/javalin/javalin/releases) |
| jte and its Maven plugin | 3.2.5 (Javalin 7.3.0 builds with 3.2.4) | Apache-2.0 | No policy found | [Central](https://repo1.maven.org/maven2/gg/jte/jte/), [precompiling](https://jte.gg/pre-compiling/) |
| H2 | 2.6.260 (2026-12-18), with fixes for endless lock waits and deadlock handling | MPL-2.0 or EPL-1.0 | No policy found | [changelog](https://www.h2database.com/html/changelog.html), [license](https://www.h2database.com/html/license.html) |
| MySQL Server | 8.4.13 LTS, index digest `sha256:40cbe63f35f4ebcf8261d4bf3eceabce8a7d0043fef38b36315206a0c91a60ea` | GPLv2 with an added linking permission (`LICENSE` in the 8.4.13 distribution) | Premier Apr 2029, extended Apr 2032 (third-party page) | [endoflife.date](https://endoflife.date/mysql), [Docker Hub](https://hub.docker.com/_/mysql) |
| MySQL Connector/J | 26.10.0 (supports MySQL 8.4+, Java 8+) | GPLv2 with Universal FOSS Exception | Not confirmed | [versions](https://dev.mysql.com/doc/connector-j/en/connector-j-versions.html), [POM](https://repo1.maven.org/maven2/com/mysql/mysql-connector-j/26.10.0/) |
| HikariCP | 7.1.0 | Apache-2.0 | No policy found | [Central](https://repo1.maven.org/maven2/com/zaxxer/HikariCP/) |
| Commons CSV | 1.14.1 | Apache-2.0 | No policy found | [Central](https://repo1.maven.org/maven2/org/apache/commons/commons-csv/) |
| SLF4J simple | 2.0.20 | MIT | No policy found | [Central](https://repo1.maven.org/maven2/org/slf4j/slf4j-simple/) |
| JUnit | 6.1.3 (6.2 is a milestone) | EPL-2.0 | No policy found | [guide](https://docs.junit.org/current/user-guide/) |
| Maven | 3.10.3 | Apache-2.0 (`LICENSE` in the distribution) | While in the last two GA series | [history](https://maven.apache.org/docs/history.html) |
| Maven Wrapper | 3.3.4. Skips 3.4.0, released 2026-12-25 | Apache-2.0 | No policy found | [releases](https://github.com/apache/maven-wrapper/releases) |
| Surefire, Failsafe | 3.7.0 (2026-12-13); JUnit 6 pairing proven in slice 1 | Apache-2.0 (`META-INF/LICENSE` in the plugin jars) | No policy found | [Central](https://repo1.maven.org/maven2/org/apache/maven/plugins/maven-surefire-plugin/) |
| Password hashing | JDK built-in | With the JDK | With the JDK | [OWASP](https://cheatsheetseries.owasp.org/cheatsheets/Password_Storage_Cheat_Sheet.html) |

Behaviour sources:
- [S1] [InnoDB isolation levels](https://dev.mysql.com/doc/refman/8.4/en/innodb-transaction-isolation-levels.html)
- [S2] [H2 SELECT](https://www.h2database.com/html/commands.html)
- [S3] [InnoDB locks set by statements](https://dev.mysql.com/doc/refman/8.4/en/innodb-locks-set.html)
- [S4] [H2 error codes](https://www.h2database.com/javadoc/org/h2/api/ErrorCode.html)
- [S5] [InnoDB error handling](https://dev.mysql.com/doc/refman/8.4/en/innodb-error-handling.html), [deadlocks](https://dev.mysql.com/doc/refman/8.4/en/innodb-deadlocks-handling.html)
- [S6] [OWASP password storage](https://cheatsheetseries.owasp.org/cheatsheets/Password_Storage_Cheat_Sheet.html)

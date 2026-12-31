# Development notes

GitHub records December 30, 2026 (UTC) as the creation date of this repository. Earlier commit dates include reconstructed milestones and cannot establish the original development timeline. For example, the [version of SPEC.md recorded on 2017-01-09](https://github.com/MohitDesabathina/student-management-system/blob/ff647ad8bebe28908d755486e9a0c4820f4b95ad/SPEC.md) contains a reference to 2026-12-27.

An [earlier edit](https://github.com/MohitDesabathina/student-management-system/commit/b1afff6fe6c7313abc0ff40d48b36d3e06339f9a) removed the portfolio approval and version-check dates from the specification. Those dates refer to the portfolio review.

OpenAI Codex assisted with documentation and CI configuration. See the [workflow](.github/workflows/ci.yml) for the checks it runs and [GitHub Actions](https://github.com/MohitDesabathina/student-management-system/actions/workflows/ci.yml) for results by commit. The [benchmark notes](BENCHMARK.md) describe the available measurements.

## Historical log

The entries below retain the original build notes. Pending tasks, local paths and packaging results reflect those runs. Some referenced files are outside this repository. Follow the [README](README.md) for current instructions.

# Status: 01 Student Management System

State: **final verification PASS**. The exact final working tree passed clean setup, clean-copy full verification and main-copy full verification with real MySQL 8.4. The independent static audit scored **4.88/5, PASS**; its documentation and screenshot findings are addressed.
Next: save the runtime-reconciled audit, record the portfolio status and lessons, and start App 02.
Toolchain: portable JDK 21 and MySQL 8.4 from the harness `.tools` folder; app scripts use only `JAVA_HOME` or `PATH`.
Schema: **version 3**. Versions 1 and 2 are not migrated; delete the demo database and run `setup` again.

## Current verification, 2026-12-27

These are the final results on the integrated working tree. The benchmark and fail-first sections below are historical evidence, not additional claims from these runs.

| Check | Evidence | Result |
|---|---|---|
| Final clean export integrity | `swarm-quality-final/app01-final-export.log` and `app01-final-integrity-recheck.log` | **PASS**: 164 tracked files plus `SetupScriptTest.java`, 165 total; zero missing, extra or SHA-256 mismatched files at export and after verification |
| Final clean `setup.bat`, Docker-free | `swarm-quality-final/app01-final-clean-setup.log`; native Windows 8.3 path | **PASS, exit 0**: 171 unit tests with zero failures/errors/skips; demo initialized; Maven 2 min 21 s |
| Final clean `REQUIRE_MYSQL=1 verify.bat full` | `swarm-quality-final/app01-final-clean-verify-mysql.log` | **PASS, exit 0**: 171 unit tests and 82 integration tests, including 73 on real MySQL 8.4 and 9 lite jar/script tests; zero failures/errors/skips; `BUILD SUCCESS`; 4 min 18 s; `MYSQL: PASS (73 tests)` |
| Final main `REQUIRE_MYSQL=1 verify.bat full` | `swarm-quality-final/app01-final-main-verify-mysql.log` | **PASS, exit 0**: the same 171 + 82 totals, 73 MySQL tests, zero failures/errors/skips; `BUILD SUCCESS`; 4 min 05 s; `MYSQL: PASS (73 tests)` |
| Current fast verify | `./verify.bat fast` | **PASS**: 171 tests; zero failures/errors/skips; `BUILD SUCCESS` |
| Independent static audit | fresh read-only review | **4.88/5, PASS**; all five lenses passed, with no critical, high or medium findings |

The earlier `d04520c` baseline passed 169 unit tests and 81 integration tests, including 72 on MySQL. The term-aware audit regression added one unit and one inherited MySQL integration test; the setup-exit regression added one unit test, producing the final 171-unit, 82-integration and 73-MySQL totals.

The integration logs include `CrashIT`, `MySqlCrashIT`, `MySqlOutageIT`, `MySqlSmokeIT`, `NotRunningIT`, `SmokeIT`, and the MySQL audit, authentication, concurrency, CSV, enrolment-rule, grade, seed and transcript suites. MySQL concurrency exercised both error 1205 and error 1213 retries. All final MySQL runs were sequential, and their start/stop exits were 0.

## Post-review findings N1–N9

The named automated tests below passed in the fresh main-copy full verify unless a row explicitly points to benchmark or document evidence instead.

| Item | Fix now present | Evidence |
|---|---|---|
| N1: indistinguishable sections | Every section has a visible code such as `TWIN-02`; the list also names its instructor. Codes appear in controls, confirmations, refusals, rosters and transcripts. | `SectionCodeTest` creates two sections of one course and checks all of those surfaces. `docs/screenshot.png` was refreshed from the current authenticated UI in headless Edge at 1440×1200. |
| N2: audit rows used only internal ids | Accepted and refused changes record `student=<number> section=<code> term=<term>`; numeric entity ids remain stored. Unknown or overlong student numbers are bounded and safe to log. A missing section remains `section=unknown` without a fabricated term. | `AuditTest`, including the same section code in two terms; current fast verify with 171 tests |
| N3: import scanned every student and hid the cost | Import looks up only uploaded number/email keys through unique-key indexes, in IN lists of at most 500 keys joined into one statement. Constraint races rerun the check and report row errors. | `CsvImportTest`, `MySqlCsvImportIT`; `docs/benchmarks/import.txt` measures both 1-row and 5,000-row imports into 100,000 existing students |
| N4: unjustified pool size | Pool sizes 5, 10, 20 and 40 were each measured on spread and hot-section workloads in four three-run passes. Size 10 remains the chosen default, not a claimed universal optimum. | `docs/benchmarks/pool.txt`; pool table below; SPEC ADR 6 |
| N5: stalled MySQL could hang requests | MySQL connections set a 3 s connect timeout and 10 s socket timeout in code, regardless of URL omissions. A proxy that accepts data and never answers produces bounded 503s and recovery without an app restart. | `Dialect`, `Database`, `MySqlOutageIT.aDatabaseThatStopsAnsweringIsA503InBoundedTimeNotARequestThatHangs`; fresh real-MySQL pass |
| N6: crash recount stopped before restart | The crash harness proves requests were in flight, requires at least 100 confirmed changes, checks database invariants after the kill, restarts the packaged app, then recounts every section through its roster. | Shared `Crash` harness; `CrashIT` and `MySqlCrashIT`, both in the fresh integration pass |
| N7: missing browser headers and unsafe login detail | CSP, frame denial, MIME sniffing protection and no-referrer headers cover pages, redirects, static files, errors and requests rejected before routing. Failed sign-ins record a typed username only when it names an account. | `SecurityHeadersTest`; `AuthServiceTest`, `MySqlAuthIT`, especially `aFailedSignInRecordsTheUsernameOnlyWhenItNamesAnAccount` |
| N8: smaller UI gaps | Full sections say `Full` instead of offering Enrol; prerequisites are shown before an attempt; signed-in pages name the account; import confirmation is a one-time session message and ignores `?imported=` values. New sign-ins do not inherit an earlier user's flash message. | `InterfaceTest`, `ImportPageTest`, `ConfirmationTest` |
| N9: stale or contradictory documents | SPEC now points to STATUS for measurements, README links BENCHMARK, and current raw files back the post-fix tables below. STATUS and the README screenshot have been refreshed. | Reading SPEC.md, README.md and BENCHMARK.md; raw files in `docs/benchmarks/`; current UI screenshot. Final clean setup and full verification both passed. |

Additional post-review coverage includes exact case-insensitive-only student-number matching on both engines (`EnrolmentRulesTest`, `MySqlEnrolmentRulesIT`) and readable placeholder contrast in light and dark themes (`ContrastTest`).

## Fix round 1, historical implementation record

| Item | What changed | Proven by |
|---|---|---|
| F1, F4 | Admin enrols by student number; no page lists students; lookup at `/admin/students`; one-time message after every change | `AdminEnrolTest`, `ConfirmationTest` |
| F2 | One warning per retry and per 503, one error per 500, without messages or personal data; pool logging is on | `LoggingTest`, `TxTest.everyRetryIsLogged...` |
| F3 | SPEC points at `CrashIT` and `MySqlCrashIT`, which recount every section | those tests; N6 above describes the later post-restart strengthening |
| F5 | Stylesheet, viewport, headings in words, and distinct 404 and 500 pages | `PageTest`; refreshed `docs/screenshot.png` |
| F6 | 30 minute idle timeout, `no-store` on signed-in pages | `SessionTest` |
| F7 | Startup and seeding go through `db.Tx` | `TransactionOwnershipTest` |
| F8, F9 | README states when it was built; SPEC matches what is proven | reading; N9 above lists remaining documentation work |
| F10 | C4 asserts at least 30 enrolments, 15 drops and 5 capacity changes | C4; fresh counts above |
| F11 | Raw output in `docs/benchmarks/`, throughput, exit codes and pool wait | performance section below |
| Code notes | Seed indexes are numbers; refused audit rows are written in `service/Audited.java` | `SeedDataTest`, `AuditTest` |
| Case duplicates on H2 | Unique lower-case key columns, introduced in schema 2; current schema is 3 | `CsvImportTest`, `MySqlCsvImportIT` |
| Rows after a bad quote | The report says they were not checked | `CsvImportTest.aMalformedQuote...` |
| Invisible or control-character names | Rejected | `CsvImportTest.namesWithout...` |
| Lost demo passwords | The file is written before any data | `SmokeIT.aSetupThatCannotWrite...` |
| `ADMIN` on one engine only | Sign-in ignores case, and only case, on both | `AuthServiceTest`, `MySqlAuthIT` |
| `;` in a path | Explained by the app (data folder) and by `setup` and `verify` (app folder) | `SmokeIT`, `NotRunningIT` |
| `setup` while running | `setup` and `verify full` stop first | `NotRunningIT`; historical manual row below |

Tests changed because behaviour did: the enrol form field (`studentId` to `studentNumber`) in `Crash`, `ErrorPathTest`, `OwnershipTest`, `RouteRoleMatrixTest` and the load tool; the schema version message; CSV messages for names containing line breaks; and `GradeService.setGrade`'s return value.

## Historical post-fix performance measurements, 2026-12-27

These figures come from the raw files in `docs/benchmarks/`; they were **not** rerun by the fresh 4 min 12 s full verification above. Windows 11 Pro, i5-12500T (6 cores, 12 threads), 15.7 GB RAM, H2 file, app under `-Xmx512m`. Load tool and server ran on the same machine; CPU load was 33% before the original runs, from other programs. Percentiles are nearest-rank. Every raw command recorded here exited 0.

The load tool is closed-loop: each of 50 clients sends its next request only after the last answer. It therefore shows less queueing delay than independently arriving users would see, and throughput is what 50 such clients reached, not a capacity limit. Runs have no warm-up.

| Workload | Sample and statuses | p50 | p95 | p99 | max | Throughput | Target / result | Raw |
|---|---|---:|---:|---:|---:|---:|---|---|
| 2,000 admin enrol requests, 20 sections | 3 runs, n=6000, all 303 | 47 ms | 171 ms | 281 ms | 658 ms | 709–847/s per run | p95 < 250 ms: **met** | `spread.txt` |
| Same, all on one section | 3 runs, n=6000, all 303 | 56 ms | 160 ms | 232 ms | 520 ms | 690–818/s per run | p95 < 1 s and no 5xx: **met** | `hot.txt` |
| Admin `GET /sections`, 5,200 students; 42,717-character page | 3 runs, n=6000, all 200 | 27 ms | 114 ms | 232 ms | 816 ms | 1,120–1,264/s per run | no target set | `sections.txt` |
| Import 1 valid row into 100,000 students | n=10, all 303 | 156 ms | 369 ms | 369 ms | 369 ms | — | no target set | `import.txt` |
| Import 5,000 valid rows into 100,000 students | n=10, all 303 | 653 ms | 1,720 ms | 1,720 ms | 1,720 ms | — | < 5 s: **met** | `import.txt` |
| `run.bat` to first page | n=20, all 200 | 1.360 s | 1.440 s | 1.461 s | 1.461 s | — | < 5 s: **met** | `start.txt` |
| `verify.bat fast`, dependencies cached | n=5 | 45.8 s | 50.2 s | — | 50.2 s | — | < 60 s: **met** | `verify-fast.txt` |

The historical `verify-fast.txt` reports 169 unit-test executions in each of its five runs. The fresh full verification at `d04520c` also reports 169; the current integrated tree reports 171 in fast verification.

### Pool-size comparison (N4)

Each cell below lists aggregate p95 latency for passes 1–4 in order. Every pass contains three 2,000-request runs, so each pool/workload combination covers n=24,000 requests. All responses were 303 and every command exited 0.

| Pool size | Spread p95, passes 1–4 | Hot-section p95, passes 1–4 |
|---:|---|---|
| 5 | 209, 218, 143, 121 ms | 168, 222, 131, 233 ms |
| 10 | 198, 150, 130, 140 ms | 156, 212, 132, 152 ms |
| 20 | 103, 168, 126, 129 ms | 218, 173, 217, 264 ms |
| 40 | 156, 247, 164, 149 ms | 288, 229, 194, 202 ms |

All tested sizes met the stated p95 targets in these runs. Pool 20 was often faster for the spread workload, while pools 20 and 40 generally had worse hot-section tails; run-to-run variation is substantial. The data supports 10 as a reasonable default, not as a universally fastest setting. MySQL pool sizes were not benchmarked. Raw output: `docs/benchmarks/pool.txt`.

### Where the wait goes

One instrumented run each used JDK Flight Recorder (`-Dbench.jfr=true`), 2,000 requests and the default pool of 10. Recording slows the server, so these latencies are not interchangeable with the primary table.

| Mean time, ms per request | 20 sections | 1 hot section |
|---|---:|---:|
| Latency seen by the client | 60.4 | 74.0 |
| Waiting for a free pool connection | 37.33 | 55.07 |
| Waiting for an H2 row lock | 0.28 | 10.57 |
| Waiting on H2 internal locks | 7.31 | 0.64 |
| `FileWrite` on the request thread | 0.05 | 0.16 |

Most time in both cases is spent queueing for one of the 10 connections. With one hot section, more time moves to the section row lock and less to H2's internal locks. Unlike the older summary, the current raw JFR output does record `FileWrite` events. Those events do not prove durability against machine power loss, which remains NOT RUN. Raw output: `waits-spread.txt` and `waits-hot.txt`.

MySQL was not benchmarked; the performance targets name H2.

## Historical fail-first and manual evidence

All rows in this section are earlier evidence on 2026-12-27, from Git Bash with `. scripts/env.sh` sourced in the harness root unless noted. They are preserved because they show that the tests and guards can fail; they are not presented as fresh reruns at `d04520c`.

### Fix round 1

| Check | Exact command or procedure | Exit / output |
|---|---|---|
| Round 1 tests failed first: data rules | `mvnw -o test` on `CsvImportTest`, `AuthServiceTest` and their MySQL twins | 1; 44 run, 13 failures |
| Ownership, logins, `;` | `TransactionOwnershipTest`; `SmokeIT` | 1; 1 failure; 4 run, 2 failures |
| Logging and sessions | `LoggingTest`, `SessionTest`, `TxTest` | 1; 16 run, 6 failures |
| Admin enrol and pages | `sms.web.*Test` | 1; 55 run, 17 failures |
| Setup guard | `NotRunningIT` | 1; 2 run, 2 failures |
| C4 minimum can fail | all capacities set to 0 | 1; `ENROL succeeded only 0 times`; restored |
| `setup.bat` while running, before | in a copy under `target/` | 1; all 100 files in `target/classes` deleted |
| `setup.bat` and `setup.sh` while running, after | same | 1; `still running`; 229 files before and after; app still answered 200 |
| `;` folder | copy in `target/semi;colon` | before: `setup.bat` 1, `ClassNotFoundException`; after: all four scripts 1 with the reason |
| `WRITE_DELAY=0` removed | `CrashIT`, `SmokeIT`, repeated | `CrashIT` failed in all 3 runs; `SmokeIT` failed in only 2 of about 7. `CrashIT` is the reliable guard; restored |
| Pages in real Edge | headless, DevTools protocol, 360 and 1200 px, light and dark | no sideways page scroll |

### Earlier rounds and environment checks

| Check | Exact command or procedure | Exit / output |
|---|---|---|
| Slice 1 tests failed first | `./mvnw.cmd -B test` with stubbed code | BUILD FAILURE, 13 run, 13 errors `not yet` |
| Slice 1 `SmokeIT` with `WRITE_DELAY=0` removed | `./mvnw.cmd -B -o verify` | failed that once; later repetition showed it was not a reliable guard |
| Slice 2 tests failed first | `./verify.bat fast` with stubbed code | 1; 58 run, 25 failures, 15 errors |
| Section lock removed (slice 2) | `./mvnw.cmd -B -o test -Dtest=ConcurrencyTest` | 1; C1, C2 and C4 hit the CHECK, C8 lock test fails; restored |
| Student lock removed (slice 2) | same | 1; C3 sells both sections; restored |
| C7 stability | gatekeeper | C7 failed in about one run of six until the test's backoff was made real |
| Slices 3, 4, 5 and 6 failed first | `./verify.bat fast` or `full` with stubs | 1 each |
| Import race recovery removed | `./mvnw.cmd -o -B test -Dtest=CsvImportTest` | 1; concurrent import test errors; restored |
| Full verify without a MySQL URL, before the latest fixes | `./verify.sh full` | 0; `MYSQL: NOT RUN` |
| Unreachable MySQL (slice 2) | `./verify.bat full`, URL on port 3999 | 1; `MYSQL: FAIL` |
| `run full`, app on MySQL, restart, before the latest fixes | `./run.bat full`; `./run.sh full`, with `SMS_DB_*` set | enrolment survived; `MySqlSmokeIT` now covers the jar on MySQL |
| Historical copy to a new path with a space | `.\setup.bat`, `.\run.bat` | setup 0 in 70 s; sign-in, import and transcript worked. This earlier check is supplemented by the final clean export and full verification above |
| No outbound connection, before the latest fixes | `Get-NetTCPConnection` on the server | only loopback |
| Second copy, port in use, JDK missing | scripts | 1 with a plain message; `.bat` JDK message was fixed in slice 6 |

## NOT RUN

- **Offline setup-to-run with the network adapter off:** not rerun on the final tree. Maven verification runs offline (`-o`), uses only local dependencies, and application traffic is loopback; that does not claim a physical adapter-off test.
- Everything that needs Docker: `compose.yaml`, `run full` through Docker, the image pull in `setup`, the Compose test database in `verify full`, and data survival in the MySQL volume.
- A real MySQL server stopping and starting. `MySqlOutageIT` uses a loopback proxy to cut or stall connections instead.
- Mac. The `.sh` scripts ran only in Git Bash on Windows; the `lsof` branch of `scripts/not-running.sh` has never run.
- Full verify without a MySQL URL after the latest fixes.
- Power loss during a commit.
- MySQL performance and MySQL pool-size benchmarking.

## Deviations

- The read-only roster page was built in slice 3, although no slice named it: instructor ownership needs it.
- `run full` also accepts any MySQL 8.4 through `SMS_DB_URL`, `SMS_DB_USER` and `SMS_DB_PASSWORD`.
- `MySqlOutageIT` needs `MYSQL_TEST_URL`, not Docker; it uses the loopback proxy described above.
- Schema version 3 has no migration from version 1 or 2: delete the demo data and set up again.
- The admin lookup finds by exact student number only, ignoring letter case; there is no name search.

## Open limitations

- The Maven 3.10.3 Windows launcher cannot resolve its boot JAR when the full Maven-home path is too long (the clean-run path reached 273 characters). The unmodified scripts passed through Windows' native 8.3 short path; use a shorter checkout path or the same 8.3 workaround on affected machines.
- C6 checks that a grade change racing an enrolment ends in one of the two serial results. It cannot by itself detect a missing lock.
- The mid-statement connection-loss branch in `Tx` is covered by `TxTest`; on MySQL the outage test meets the loss earlier.
- Sign-in page visits each create an in-memory session until it idles out; there is no limit on their number.
- The audit log has no application edit path, but direct database access can alter it; it is not tamper-proof.

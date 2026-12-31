# Student Management System

Two students request the last seat at the same time. This Java application locks the relevant rows and rechecks capacity inside the transaction. The concurrency tests exercise competing enrollment requests.

[Implementation](src/main/java/sms/db/Tx.java) · [Tests](src/test/java/sms/service/Concurrency.java) · [Specification](SPEC.md) · [Screenshot](docs/screenshot.png) · [CI runs](https://github.com/MohitDesabathina/student-management-system/actions/workflows/ci.yml)

[Regression test](https://github.com/MohitDesabathina/student-management-system/blob/e6506232185744cd181778d7c237f9f02ea9932f/src/test/java/sms/service/Concurrency.java#L120) · In each of 100 rounds, 32 students compete for the last seat. Exactly one should succeed.

> **Project history.** Published on GitHub in December 2026. The commit history includes reconstructed milestones. [Development notes](STATUS.md) explain the dates and the scope of the tests.

See [the specification](SPEC.md) for enrollment rules and [test coverage](STATUS.md) for platform limits.

[BENCHMARK.md](BENCHMARK.md) compares the features with openSIS and Gibbon.

![The administrator's section list with section codes, instructors and prerequisites](docs/screenshot.png)

## Run it

On the Sections page, search by course code, title, term or instructor. Words can be in any order. Choose Seats available for open terms with seats, ordered by fewest remaining. The summary covers all text matches before the view filter. A last-seat label is a snapshot. Prerequisites and capacity are rechecked when you submit. Students can show their own enrollments and instructors can find their own teaching assignments. Reset clears the query. The address is bookmarkable, so avoid putting private data into search.

Needs JDK 21 (`JAVA_HOME` or `PATH`). The first setup needs a network; after that the app runs offline.

| Windows | Mac |
|---|---|
| `setup.bat` | `./setup.sh` |
| `run.bat` | `./run.sh` |

Open http://127.0.0.1:7070 and press Ctrl+C to stop (on Windows, answer Y if asked to end the batch job). Set `PORT` to use another port. Setup writes the demo logins (admin, instructor1 to 5, students s0001 to s0200) to `.runtime/demo-logins.txt`.

## What it does

- Students enroll in and drop sections, with capacity, prerequisite, duplicate-course and closed-term rules. Row locks with retry keep the seat count right under load.
- Every section has a code such as CS101-02 and a named instructor. The list shows what each course requires, and tells a student when a section is full.
- Instructors see the rosters of their own sections and enter or correct grades. A form loaded before someone else's change is rejected.
- Transcripts show each term, in-progress courses, term GPA and cumulative GPA.
- The administrator enrolls a student by student number or drops any student, looks a student up to read the transcript, changes capacity, imports students from CSV and reads the audit log.
- Every change is confirmed by a message that names what changed. The audit log names the student number, section code and term, for refused changes too.
- Every page says who is signed in. A session ends after 30 idle minutes.
- Sign-in ignores the case of the username.

CSV import takes UTF-8 with the header `student_number,full_name,email`, at most 1 MB and 5,000 rows. One bad row means nothing is saved, and every bad row is listed. `samples/` holds a valid file and one with errors. Imported students get no sign-in.

There is no login throttling or account management; this is a local demo on loopback. SPEC.md gives the reasons.

## When something goes wrong

The app writes warnings to the terminal: each retry after a deadlock or lock timeout, and each 503 with its code, attempt, SQLState and route. No names or typed values are logged. The code shown on an error page is the one in the log.

On MySQL the app gives up on a server that stops answering (3 s to connect, 10 s for an answer) and shows a 503.

Stop the app before running `setup` or `verify full` again; both refuse while it runs from this folder. Data made by an older build (schema version 1 or 2) is not converted: preserve the original data and run `setup` in a fresh directory with an empty, dedicated database.

## Full profile (MySQL 8.4)

`run.bat full` or `./run.sh full` runs the app on MySQL.

- With `SMS_DB_URL` (for example `jdbc:mysql://127.0.0.1:3306/sms`), `SMS_DB_USER` and `SMS_DB_PASSWORD` set, it uses that server. It creates and seeds the tables if the database is empty; its logins go to `.runtime/demo-logins-full.txt`.
- Without them it needs Docker: it writes passwords to `.env` once and starts the MySQL in `compose.yaml`. The Docker setup is **untested**.

The Mac scripts have been run only in Git Bash on Windows, not on a Mac.

## Check it

`verify.bat fast` or `./verify.sh fast` runs the unit and concurrency tests on H2. `full` adds packaging, smoke tests on the built jar, and the MySQL tests when `MYSQL_TEST_URL` (a database ending in `_test`), `MYSQL_TEST_USER` and `MYSQL_TEST_PASSWORD` are set, or Docker is running. Otherwise its last line says `MYSQL: NOT RUN`.

Measured performance is in STATUS.md, with the raw output in `docs/benchmarks/`. The load tool is `src/test/java/sms/bench/LoadTool.java`; its runs have no warm-up.

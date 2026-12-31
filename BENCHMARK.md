# Student Management System feature comparison

For measured performance, see the [load and startup logs](docs/benchmarks/) and [run notes](STATUS.md). The feature comparison below is a documentation review.

Compared on 2026-12-27 with openSIS (Community Edition 9.3 on [GitHub](https://github.com/OS4ED/openSIS-Classic); hosted editions and help pages carry no version) and Gibbon ([v30.0.03](https://github.com/GibbonEdu/core/releases/latest)). Neither product was installed or run: their cells report what their own pages say. Where the official docs were silent, a cell links the project's forum and says so. "Not found" means the linked page does not state it, not that the product lacks it.

Paths are under `src/main/java/sms/` unless they start with another folder. Test names are methods under `src/test/java/sms/`. Tests were not re-run for this benchmark; [STATUS.md](STATUS.md) records the last run.

## Enrolment

| Feature | This app | openSIS | Gibbon | Gap resolution |
|---|---|---|---|---|
| Section capacity | yes: `service/EnrolmentService.java:92`, `fullSectionIsRefused` | yes, seats shown and checked on request approval [source](https://help.opensis.com/portal/en/kb/articles/manage-student-course-requests) | yes in the Class Enrolment add-on [forum](https://ask.gibbonedu.org/t/class-enrolment-v1-4-00-bug-fixes-and-server-side-checks-for-review/15605) | built |
| No oversell under parallel requests | yes: `service/EnrolmentService.java:72` (locks student, then section), `c1LastSeatGoesToExactlyOneOf32StudentsIn100Rounds`, `c2TwoHundredStudentsFillExactlyThirtySeats`, control `c5ControlWithoutTheLockOversells` | not found [source](https://help.opensis.com/portal/en/kb/articles/course-sections) | add-on recounts inside a table lock, reported by its forum post [forum](https://ask.gibbonedu.org/t/class-enrolment-v1-4-00-bug-fixes-and-server-side-checks-for-review/15605) | built |
| Prerequisites with a minimum grade | yes: `domain/Prerequisites.java:18`, `prerequisitesMustBeGradedHighEnoughAndAreNamedWhenMissing` | yes, checked against historical grades [source](https://opensis.com/features) | not enforced by Course Selection 1.2.12, per a forum tester [forum](https://ask.gibbonedu.org/t/course-selection-v1-2-12-test-findings-and-some-thoughts-on-university-use/15606) | built |
| One section per course and term | yes: `service/EnrolmentService.java:82`, `c3OneStudentGetsOneSectionOfACourseIn100Rounds` | not found [source](https://opensis.com/features) | not found [source](https://gibbonedu.org/features/) | built |
| Drop, with graded and closed-term rules | yes: `service/EnrolmentService.java:101`, `gradedOrClosedEnrolmentsCannotBeDropped`, `dropFreesTheSeatOnceAndReEnrollingReusesTheRow` | partial: re-enrolment of dropped students [source](https://opensis.com/features); section drop rules not found [source](https://help.opensis.com/portal/en/kb/articles/course-sections) | not found [source](https://docs.gibbonedu.org/tutorials/school-setup/student-enrolment) | built |
| Student requests or self-enrols | yes: `web/WebApp.java:128`, `studentTakesTheLastSeatAndTheNextOneIsTold` | course requests approved by authorised users [source](https://help.opensis.com/portal/en/kb/articles/manage-student-course-requests) | yes with add-on modules [source](https://gibbonedu.org/extend/) | built; this app has no approval step because the registrar's rules are checked by the system |
| Course waitlist | no | not found; "Wait-listed" is an admissions status [source](https://opensis.com/features) | not found [source](https://gibbonedu.org/extend/) | out of scope: a waitlist needs a promotion policy (order, offer expiry, rechecking prerequisites at promotion) and a way to tell the student. Half of it would be worse than a clear "full" |
| Timetable and clash detection | no | yes, several schedule types [source](https://opensis.com/features) | yes, timetables and rooms [source](https://gibbonedu.org/features/) | out of scope: scheduling is a separate constraint problem. Sections here have no meeting times, so no clash claim is made |

## Grades and records

| Feature | This app | openSIS | Gibbon | Gap resolution |
|---|---|---|---|---|
| Final grade entry by the instructor | yes: `service/GradeService.java:32`, `theInstructorEntersAndCorrectsAGradeAndEachChangeIsAudited`, `onlyTheSectionsInstructorSetsAGrade` | yes [source](https://opensis.com/products/grades-and-transcripts) | yes, markbook [source](https://gibbonedu.org/features/) | built |
| Stale grade form rejected | yes: `service/GradeService.java:53`, `aStaleFormIsRejectedAndOverwritesNothing` | not found [source](https://opensis.com/products/grades-and-transcripts) | not found [source](https://gibbonedu.org/features/) | built |
| Assignments, weighting, rubrics | no | yes, weighted assignment types [source](https://opensis.com/features) | yes, markbook and rubrics [source](https://gibbonedu.org/features/) | out of scope: this is a gradebook. The app owns the record of final grades, which is what prerequisites and transcripts read |
| Term and cumulative GPA | yes: `domain/Gpa.java:16`, `handComputedTable`, `listsGradedAndInProgressCoursesByTermWithTermAndCumulativeGpa` | yes, weighted and unweighted [source](https://opensis.com/products/grades-and-transcripts) | no built-in GPA calculation found; a forum answer works averages from report grades [forum](https://ask.gibbonedu.org/t/honor-roll-lists-gpa-lists/8657) | built; unweighted and credit-based only, because weighting scales differ by school |
| Printable transcript | yes: `service/TranscriptService.java:35`, `src/main/resources/style.css:152`, `listsGradedAndInProgressCoursesByTermWithTermAndCumulativeGpa`, `aStudentReadsOnlyTheirOwnTranscript` | yes, with templates [source](https://opensis.com/products/grades-and-transcripts) | yes, as a published PDF report [source](https://docs.gibbonedu.org/administrators/reports/publishing) | built; one HTML layout printed by the browser |
| Repeated-course grade replacement | no, every graded attempt counts | withdrawal grades can be left out of GPA; replacement not found [source](https://opensis.com/features) | not found [source](https://gibbonedu.org/features/) | out of scope: the policy differs by school. The rule used is stated in the spec and does not hide any attempt |
| Graduation requirements | no | yes, Advanced edition and above [source](https://opensis.com/feature-comparison) | not found [source](https://gibbonedu.org/features/) | out of scope: needs a degree-program model. Prerequisites already show rule checking over academic history |

## Access, audit and data

| Feature | This app | openSIS | Gibbon | Gap resolution |
|---|---|---|---|---|
| Role-based access | yes, three fixed roles: `web/WebApp.java:119`, `web/Routes.java:35`, `eachRouteLetsInItsRolesAndNobodyElse` | yes, custom profiles [source](https://opensis.com/features) | yes, custom roles and per-action permissions [source](https://docs.gibbonedu.org/tutorials/school-setup/roles-permissions) | built. Editable permissions are out of scope: fixed roles can be tested exhaustively, route by role |
| Cannot reach another user's records by changing an id | yes: `service/EnrolmentService.java:161`, `aStudentCannotDropAnotherStudentsEnrolment`, `anInstructorSeesOnlyTheirOwnRosterAndTheRefusalIsLogged` | not found [source](https://opensis.com/features) | not found [source](https://docs.gibbonedu.org/tutorials/school-setup/roles-permissions) | built |
| Audit log of changes and refusals | yes, written in the same transaction: `service/Audited.java:24`, `service/EnrolmentService.java:97`, `eachChangeWritesOneRowAndARepeatWritesNone`, `refusalsAreLogged`, `whenTheAuditInsertFailsTheChangeIsRolledBack` | access log and data edit histories [source](https://opensis.com/features) | system log with actor and action [source](https://docs.gibbonedu.org/explanation/development/functions/logs) | built. Not tamper-proof against direct database access |
| CSV import of students with row errors | yes, all or nothing: `service/ImportService.java:34`, `everyBadRowIsReportedWithLineColumnAndReasonAndNothingIsSaved` | yes, Excel template with validation errors; all-or-nothing not stated [source](https://help.opensis.com/portal/en/kb/articles/student-bulk-data-import-or-update) | yes, Import From File [source](https://docs.gibbonedu.org/administrators/getting-started/importing-users/), with dry run [forum](https://ask.gibbonedu.org/t/data-import-module/970) | built |
| Import updates existing students, dry run | no, existing rows are reported as errors: `duplicatesAgainstTheDatabaseIgnoreCase` | updates yes [source](https://help.opensis.com/portal/en/kb/articles/student-bulk-data-import-or-update) | dry run yes [forum](https://ask.gibbonedu.org/t/data-import-module/970) | out of scope: insert-only and all-or-nothing means a bad file cannot overwrite a record. A failed import already acts as a dry run |
| Create courses, terms and sections in the UI | no, seeded; capacity only: `service/EnrolmentService.java:130`, `onlyAnAdminChangesCapacityAndNeverBelowTheSeatsTaken` | yes, Course Manager [source](https://opensis.com/feature-comparison) | yes [source](https://gibbonedu.org/features/) | out of scope: plain forms that add no new consistency problem. Capacity is editable because it does |
| Accounts, password reset, login throttling | no. Seeded sign-ins only; imported students get none | password rules and reset [source](https://opensis.com/features) | user administration [source](https://gibbonedu.org/features/) | out of scope: a loopback-only local demo with synthetic people. A networked deployment would need all three before any real user |
| Parent portal, messaging | no | yes [source](https://opensis.com/feature-comparison) | yes [source](https://gibbonedu.org/features/) | out of scope: a fourth role and a delivery channel, unrelated to enrolment integrity |
| Attendance, fees | no | yes; fees from Essential edition [source](https://opensis.com/feature-comparison) | yes [source](https://gibbonedu.org/features/) | out of scope: separate domains outside the approved features |
| Public API | no | yes, Advanced edition and above [source](https://opensis.com/feature-comparison) | not found [source](https://gibbonedu.org/features/) | out of scope: there is no external client, so an API would be an untested surface with its own authentication |

## Where this app is deliberately smaller

It covers one path: enrol, grade, transcript, with access control, audit and import. openSIS and Gibbon run a whole school. This app has no timetable, attendance, fees, parents, messaging, admissions or catalogue editing, has fixed roles, and listens on loopback only.

## Where it does something the alternatives do not

These are things the app tests that the pages read here do not document. That is not proof that the other products lack them.

- A concurrency suite for the last seat, with a control test that must oversell when the lock is removed (`c5ControlWithoutTheLockOversells`).
- Whole-transaction retry on deadlock and lock timeout, then a clean 503 (`c7OppositeLockOrderDeadlocksIsRetriedAndBothFinish`, `c8FailureOnEveryAttemptSavesNothing`).
- A change and its audit row commit or roll back together (`whenTheAuditInsertFailsTheChangeIsRolledBack`).

No speed comparison is made. Our measurements are in [STATUS.md](STATUS.md) and apply to the H2 lite profile on one machine.

## Open gaps

No feature gap blocks sign-off: every row is built or out of scope with a reason. This benchmark does not close the verification gaps: what has not been run, such as the Docker paths and Mac, is listed under NOT RUN in [STATUS.md](STATUS.md).

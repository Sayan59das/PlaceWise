# PlaceWise - Test evidence

Every number in this file comes from a real run on the author's machine: Windows 11, **JDK 27** (compiling with
`--release 25`), built with `build.bat` (plain JDK tools, no Maven), H2 2.5 in MySQL mode as the test database.
No MySQL server was used (see "Not covered" at the end).

## 1. Result

```text
build.bat test
Built target\placewise.jar
Tests run: 394, Failures: 0, Skipped: 0
BUILD SUCCESS
```

| Quality gate | Required | Measured | Result |
|---|---|---|---|
| All tests | 0 failures | 394 run, 0 failures, 0 errors, 0 skipped | pass |
| Line coverage of every rule, insight and drive class (22 classes) | each >= 80% | together **98.6%** (711/721); lowest `StudentApplicant` 88.9% | pass (measured once, see below) |
| Line coverage of all code | - | **96.1%** (3027/3151) | - |
| Mutation check | every mutation caught | **20 of 20 killed** | pass |
| Concurrency loop | no failure in repeated runs | **10 of 10 runs passed** (112 tests per run, 1,120 executions) | pass |
| Same behaviour as before the rewrite | 0 differences | **0 differences** (section 6) | pass |

The coverage figures were measured with JaCoCo on exactly this code while the project was still built with Maven.
Maven was then removed (the build is now `build.bat` with the plain JDK tools), and the build no longer measures
coverage; the tests themselves are the same 394.

## 2. Tests by area

| Area | Test classes | Tests | What they check |
|---|---|---:|---|
| Data and checks | `ModelTest` | 56 | CGPA two decimals and half-up rounding; cleaning of roll/branch/email; every check valid and invalid (parameterized) with boundaries CGPA `0.00`, `10.00`, `10.004`, `10.005`, `10.01`, `-0.01`, semester 0/1/8/9, backlogs `-1`; all problems reported at once and in order; generic `Student.isBetween`; the ranking order of `compareTo`; branch set sorted and read-only; `SortField` |
| Eligibility and ranking | `EligibilityTest` | 27 | pass **exactly on** the CGPA and backlog limits, fail one hundredth below; several failures all reported; branch restriction, empty list = all; a rule written as a lambda; the four ranking tie-breakers and **100 shuffles give identical output**; **reference model: 5 seeds x 5,000 random students x 20 random companies, naive implementation vs production, identical eligibility, failure counts and ranked order** |
| Insights | `InsightsTest` | 15 | branch summaries and rounding; placement summary worked out by hand; "why not" (`Needs +0.70 CGPA and 1 fewer backlog`) and its agreement with the checker on 2,000 random pairs; what-if with hand-computed unlocks, the 10.00 cap, and **the real student never modified** |
| Queue, gate, thread states | `BoundedQueueTest` | 14 | FIFO; waits when full / empty (thread state `WAITING` observed by polling with a deadline, no bare `sleep`); `close()` wakes consumers and blocked producers; take what is left after close; interrupt not swallowed; **many woken producers/consumers still respect the capacity / only one takes the item** (the `while`-around-`wait` test); **4 producers x 4 consumers x 10,000 items each: nothing lost, nothing duplicated, per-producer order kept**; `StartGate`; `ThreadLifecycleDemo` sees all six states |
| Seat allocation | `CompanyBoardTest`, `DriveInvariantsTest` | 24 | free seats, waitlist, displacement by a better-ranked newcomer, promotion on withdrawal, duplicates, wrong-company application, exact audit messages; **100 arrival orders give the same selected set**; 8 threads admitting 4,000 applicants at once end with exactly the top 25; the invariant checker catches each kind of broken result (so "invariants hold" means something); generated data is valid and repeatable |
| Placement drive | `PlacementDriveTest` | 83 | **`@RepeatedTest(50)`: 200 students, 5 companies, 4 recruiters, a different seed each time** - selected never exceeds seats, nobody selected twice, every application ends in one final status, only eligible students selected, waitlist never outranks selected, **and the boards equal a naive "top seats by rank" answer**; the default demo gives exactly 426 / 40 / 104 / 276 / 6 / 33; same seed -> same outcome 10 times; 100% withdrawals; no withdrawals; 100% duplicates; queue of 1 with 1 recruiter; 700 students with 32 recruiters; empty inputs; invalid settings; audit lines and thread names; **a failing recruiter or student thread aborts the drive without hanging or leaking threads**; interrupting the caller keeps the interrupt flag; the daemon progress monitor |
| Race demo | `RaceDemoTest` | 14 | **unsafe != safe** under the same workload (safe always sells exactly the seats, unsafe oversells); a **forced** interleaving (two threads meet between check and update) oversells by exactly 1; 16 threads hammering the safe allocator sell exactly the seats; invalid settings |
| Storage (H2 in MySQL mode, the real `schema.sql`) | `StorageTest` (+ `Memory`, `Database`) | 34 | one contract run against **both** `MemoryStorage` and `DatabaseStorage`: round trips, missing gives null, duplicate roll number, unique company names, all-or-nothing batch; **rollback on a bad row leaves nothing behind**; **SQL-injection text stored literally, table intact**; **zero connections left open** after successes and failures; foreign keys and cascades; settings file (password never printed); schema runs twice; the memory-mode difference (applications kept after a delete) |
| Files | `CsvFileTest`, `AuditLogTest` | 32 | valid file, missing, folder, empty, header only, wrong header, wrong column count, non-numeric CGPA, CGPA above 10, quoted comma, unclosed quote, duplicate roll numbers, blank lines, CRLF, BOM, `1e999999999`, **10,000 rows**, **export then re-import gives the same data**; rejects file format; audit log: **8 threads x 1,000 lines, no mixed or lost line**, new-line injection impossible, append-only across runs, byte-for-byte backup |
| Reports | `ReportTest` | 8 | exact text and CSV output, empty tables, file-name safety (`../../evil` stays inside the folder), the terminal tables |
| PlacementManager | `ManagerTest` | 15 | the rules for adding, updating and deleting; every eligibility check audited; filters, top-N and paging; import with exact `rejects.csv` lines; storage failure -> "Nothing was imported"; export of every report (exact CSV content); drives through the manager |
| Terminal | `ConsoleInputTest`, `MainMenuTest` | 31 | scripted input with text, blanks, `-1`, `42`, huge numbers and end of input; every screen (exporting every report writes 24 files for the 5 sample companies); an error in one screen returns to the main menu |
| Whole program | `MainTest` | 14 | boots `Main` against H2: import -> eligibility -> **drive on stored data** -> report -> exit, checks the database contents and the audit log, and that **data survives a restart**; `--help`, bad arguments (including a bad `--port`), missing/unreachable database, shutdown with audit backup; `--web` starts the browser version without the terminal menu |
| Browser version | `WebTest` | 27 | form parsing and JSON writing; **the real server on a free port**: the page and its files are served, `../` paths give 404, a POST without the page's header is refused (403), add/update/delete with every problem listed, exact JSON answers, eligibility / ranked / why-not / what-if (checked on Tara Menon), drives, race and lifecycle, reports and exports, imports and uploads |
| **Total** | 17 test classes (+ `TestData` helper) | **394** | |

### Test strategy notes

* **No `Thread.sleep` as synchronization.** Tests wait with `TestData.awaitState(thread, WAITING)` and similar loops: polling with a deadline and a readable failure message.
* **Invariants, not exact interleavings.** Concurrent tests assert truths that hold for *every* schedule; the seeded plan and the rank-based allocation additionally make the final outcome independent of timing, so it can be compared with a naive reference.
* **`@Timeout` everywhere** concurrency is involved, so a deadlock fails the test instead of hanging the build.
* Nothing was weakened to get green. What went wrong while building is listed in section 7.

## 3. Race demo: before and after

Menu `7` -> `3` (or `RaceDemoTest`). The same 8 threads make the same 160 attempts at 6 seats; only the allocator differs.

```text
Workload: 8 threads x 20 attempts = 160 attempts for 6 seats (3 companies x 2)
UNSAFE (no synchronization):  granted 16 seats -> oversold 10
SAFE   (lock per company):    granted 6 seats -> oversold 0
Same workload, different result: that is a race condition, and the lock cures it.
```

The exact unsafe figure can differ from run to run; the safe line is always `6 / 0`. `RaceDemoTest` also forces the bad
interleaving (`theUnsafeAllocatorOversellsForSureWhenTwoThreadsInterleave`: one seat, two threads, both pass the check before
either updates -> 2 seats granted).

## 4. Mutation check (do the tests have teeth?)

`scripts\mutation-check.ps1` changes the production code on purpose, one small change at a time, and requires the relevant tests to fail.
**All 20 were killed** (run on the final code).

| # | Deliberate bug | Caught |
|---|---|---|
| 1 | `BoundedQueue.put` waits with `if` instead of `while` | yes |
| 2 | `BoundedQueue.take` waits with `if` instead of `while` | yes |
| 3 | `BoundedQueue.take` forgets `notifyAll` | yes |
| 4 | `CompanyBoard` lock removed everywhere | yes |
| 5 | board: a newcomer displaces when it should not | yes |
| 6 | board: a withdrawal promotes nobody | yes |
| 7 | recruiter skips the eligibility check | yes |
| 8 | ranking: backlog tie-break removed | yes |
| 9 | `CgpaRule` boundary becomes exclusive | yes |
| 10 | `BacklogRule` boundary becomes exclusive | yes |
| 11 | checker reports only the first failure | yes |
| 12 | validation accepts CGPA 10.01 | yes |
| 13 | what-if no longer caps CGPA at 10 | yes |
| 14 | `AuditLog.log` not synchronized | yes |
| 15 | `SafeSeatAllocator` lock removed | yes |
| 16 | JDBC transaction never switches auto-commit off | yes |
| 17 | JDBC duplicate keys not recognised | yes |
| 18 | import: rows already stored are not refused | yes |
| 19 | invariant checker's seat-overflow check disabled | yes |
| 20 | CSV doubled quotes no longer unescaped | yes |

## 5. Concurrency loop

`scripts\loop-concurrency.ps1 -Runs 10` runs only the tests tagged `concurrency` (`BoundedQueueTest`, `CompanyBoardTest`'s 8-thread test,
`PlacementDriveTest`, `RaceDemoTest`) 10 times in a row; each run includes the 50 repeated drives, so the 10 runs are 500 complete 200-student drives.

```text
run   1/10: PASS  (112 tests)
 ...                                  (runs 2-9 also PASS)
run  10/10: PASS  (112 tests)
Concurrency loop: 10/10 runs passed (100%), 112 tests per run, 1120 test executions green.
```

A pass rate of 100% does not *prove* the absence of a timing bug; together with the invariants, the forced-interleaving
tests and the 20 caught mutations it is strong evidence.

## 6. The simplification rewrite: proof that nothing changed

The code was rewritten from 123 classes in 20 packages into 49 plain classes in one package. Before the rewrite, the old
program's behaviour was recorded with a capture script, and the same script was run on the new program:

* **16 terminal sessions**: a tour through every screen and every error path, a session on empty data, input that ends
  in the middle of a prompt, the race and lifecycle demos, and 12 command-line cases (`--help`, bad options, bad port,
  missing or unreachable database, no `db.properties`, ...): the full printed text and the exit code;
* **112 web requests**: every API route, with good values and every kind of bad value, the page's files and the
  refused paths: status code, content type and the JSON answer;
* **every file written** in the data folder: reports, exports, `rejects.csv`, uploads, and the audit log.

Two captures of the old program gave **0 differences** with each other, which shows the comparison is stable. The new
program then gave **0 differences** against both. Only values that change from run to run anyway were left out: times in
milliseconds, progress lines, the race demo's unsafe numbers and retries, the temporary folder name, and the audit lines
whose wording depends on thread timing (`SELECTED` / `WAITLISTED`). Every other audit line (eligibility checks,
applications, rejections, withdrawals) was compared as well.

## 7. What testing and review found while building this

Recorded honestly; each was fixed at its cause.

| Found by | Problem | Fix |
|---|---|---|
| Adversarial review (first version) | `PlacementDrive` re-set the thread's interrupt flag *before* its `finally` block, so the shutdown `join()` calls would throw at once and leave workers running | the flag is re-asserted after the shutdown; `interruptingTheCallerStopsTheDrive...` tests it |
| Review of the first `BoundedQueue` tests | they passed even with `if` instead of `while` (items still all arrive; only the capacity is violated) | two tests that wake several waiters at once; mutations 1-2 now fail them |
| First mutation run | the harness crashed because Windows PowerShell 5.1 turned the test JVM's stderr into a terminating error | the build is now run through `cmd /c` |
| Review | closing could skip a step if an earlier step threw | `PlacementManager.close` runs every step and rethrows the first failure |
| Review (CSV) | a crafted CGPA such as `1e999999999` could allocate huge numbers | refused by size before conversion (`CsvFile`, `ConsoleInput`, `Form`); tested |
| Rewrite: storage contract test | H2 compares company names with capitals, MySQL and the memory storage ignore them, so one shared test failed on H2 | the shared test uses the exact same name; the "ignores capitals" test runs on the memory storage |
| Rewrite: behaviour capture | the race demo's "lucky run, trying again" note can appear in either version, depending on timing | the comparison ignores that note (it is not behaviour) |

Review checklist outcome: every `InterruptedException` is propagated, wrapped, or the flag is restored (the daemon
`ProgressMonitor` simply ends its own thread); the three `catch` blocks that ignore an error say why in a comment
(`Main.parsePort`, `WebServer.runUntilEnter`, `DatabaseStorage.endTransaction`); all shared mutable state is either
`synchronized`, `volatile`, never changed, or used by one thread only (see `ARCHITECTURE.md` section 5); every JDBC and
file resource uses try-with-resources.

## 8. Reproduce everything

```text
build.bat test                                                      # jar + 394 tests   (Linux/macOS: sh build.sh test)
build.bat test --tag concurrency                                    # only the concurrency tests
powershell -ExecutionPolicy Bypass -File scripts\loop-concurrency.ps1 -Runs 10
powershell -ExecutionPolicy Bypass -File scripts\mutation-check.ps1  # takes about 25 minutes; edits src/ temporarily, never run another build meanwhile
java -jar target\placewise.jar --no-db --data-dir demo-data < sample-data\demo-keystrokes.txt   # the scripted demo
```

`TestRunner` prints every failed test with its stack trace, then the totals.

## 9. Not covered (limitations)

* **A real MySQL server was never used.** The tests run the same `schema.sql` and the same SQL on H2 in MySQL mode (including `CHECK`, foreign keys with `ON DELETE CASCADE`, `AUTO_INCREMENT`, inline `INDEX`).
  Duplicate-key detection accepts both H2 (`23505`) and MySQL (`23000`/1062) codes, but the MySQL branch is exercised only by reading the code.
  Please run the program once against your own MySQL (`scripts/mysql-setup.sql`, `db.properties`) before the viva.
* Race outcomes are statistical by nature: the unsafe allocator is *very* likely to oversell in any run, so the statistical test retries up to 20 rounds;
  the forced rendezvous test is the hard proof.
* Uncovered lines are mostly `catch` branches for I/O errors and interrupts that are hard to provoke.

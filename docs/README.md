# PlaceWise - Student Placement Eligibility Checker

Course project for **Programming in Java (25CSE0202), Chitkara University.**
Team: Sayan, Ikjot, Kabir, Manmohit.

PlaceWise is a menu-driven console application that

* stores **student academic records** and **company eligibility criteria**,
* checks **CGPA, active backlogs and branch** (all failed reasons are reported, not just the first),
* generates **eligible student lists** and **ranks** students (deterministic tie-breaks, top-N, pagination),
* **exports placement reports** as text and CSV,

and goes beyond that with a "why not eligible?" explainer, a what-if simulator, a **multithreaded placement drive**
(limited seats, waitlist, withdrawals), a **race-condition demo**, CSV import with a `rejects.csv`, and a thread-safe audit log.

## 1. Requirements

| Needed | Notes |
|---|---|
| JDK 25 or newer | The build uses `--release 25`, so it also works on newer JDKs (developed on JDK 27). Nothing else: `build.bat` / `build.sh` use only `javac`, `jar` and `java`, and the libraries are in `lib/`. |
| MySQL 8 *(optional)* | Only for permanent storage. Without it run with `--no-db` (data lives in memory). |

Tests use an in-memory **H2** database in MySQL mode, so `build.bat test` needs nothing but the JDK.

## 2. Build, test, run

```text
Windows:                build.bat                         # compile + make target\placewise.jar (and target\lib\)
                        build.bat test                    # the same + all tests
Linux / macOS:          sh build.sh test

java -jar target/placewise.jar --no-db                     # try it without a database (data kept in memory)
java -jar target/placewise.jar                             # uses ./db.properties (MySQL) if the file exists
java -jar target/placewise.jar --db path/to/db.properties  # explicit settings file
java -jar target/placewise.jar --data-dir mydata           # where audit log, reports, rejects.csv go (default placewise-data)
java -jar target/placewise.jar --no-db --web               # the browser version instead of the terminal menu
java -jar target/placewise.jar --no-db --web --port 8081   # same, on another port (default 8080)
java -jar target/placewise.jar --help

run-placewise.bat            # Windows: builds if needed, starts the website, opens the browser (Enter stops it)
run-placewise.bat terminal   # the text menu instead
run-placewise.bat test       # runs ALL tests first, then starts the website
```

Keep `target/lib/` next to `target/placewise.jar`; it holds the MySQL driver.

### The browser version (for a live demo on a screen)

`--web` starts a small web server built into the JDK (nothing extra to install) and prints
`open http://localhost:8080/ in a browser`. Press **Enter** in the terminal to stop it. Without `--web` you get the
terminal menu exactly as before, so the terminal stays available as the backup if the browser or projector misbehaves.

* The page has the same nine screens as the terminal menu, with the same numbers: press `1`-`9` (and `0` for the
  overview) to switch screens, or click the rail on the left.
* It only **displays** what the Java services decide: every eligibility verdict, gap, ranking, drive and report comes from
  the same classes the terminal uses, so the two can never disagree.
* It listens on `localhost` only (not on the network), handles one request at a time, and needs no internet: the one
  font (Patrick Hand SC, SIL Open Font License) is stored in `src/main/resources/web/fonts/`.
* `--no-db` (data in memory) is the easiest way to demo: the Overview screen offers **Load the sample data** in one click.

### Using MySQL

1. Run `scripts/mysql-setup.sql` as a MySQL administrator (creates database `placewise` and user `placewise`).
2. `copy db.properties.example db.properties` (Linux/macOS: `cp`) and edit user/password.
   `db.properties` is git-ignored: **credentials are never committed**, only `db.properties.example` is.
3. Start the program. It creates the tables from `src/main/resources/schema.sql` on first start and
   fails *at start-up* with a clear message if the database cannot be reached.

### Useful commands

| Command | What it does |
|---|---|
| `build.bat test` | Full build: compile, jar, all 394 tests (`TestRunner` prints every failure and `Tests run: N, Failures: F, Skipped: S`) |
| `build.bat test --tag concurrency` | Only the concurrency tests |
| `build.bat test StorageTest,MainTest` | Only the named test classes |
| `scripts\loop-concurrency.ps1 -Runs 30` (or `sh scripts/loop-concurrency.sh 30`) | Repeats the concurrency tests and prints the pass rate |
| `scripts\mutation-check.ps1` | Breaks the code on purpose 20 ways and requires the tests to notice |

## 3. The menu

```text
 1. Students                          6. What-if simulator
 2. Companies                         7. Placement drive simulation (threads)
 3. Check eligibility                 8. Reports and export
 4. Eligible and ranked lists         9. Import CSV
 5. Explain why not eligible          0. Exit (graceful shutdown)
```

Bad input never crashes the program: blank lines, text instead of numbers, out-of-range values and a closed input
stream are all handled (see `ConsoleInput`). Business errors print `Error: ...` and return to the main menu.

### CSV formats

```text
students:   rollNo,name,branch,semester,cgpa,activeBacklogs,email
companies:  name,minCgpa,maxBacklogs,allowedBranches,packageLpa,seats      (branches separated by |, empty = all)
```

Bad rows never stop an import: they are written to `rejects.csv` (`line,reason,row`) in file order. A wrong header,
an empty or missing file is reported as one clear error. Samples live in `sample-data/`
(50 students, 5 companies, and a deliberately dirty file for the rejects demo).

## 4. Rules at a glance

* **Eligible** = `CGPA >= company minimum` **and** `active backlogs <= company maximum` **and** branch allowed
  (an empty branch list means every branch). Equality passes; one hundredth below fails.
* **Ranking** = CGPA descending, then fewer backlogs, then name (ignoring case), then roll number. Roll numbers are
  unique, so the order is total: the same input in any order gives the same output.
* **Placement drive** = students submit applications at once into a bounded queue; recruiter threads check eligibility
  and allocate seats **by rank**; extra eligible students are waitlisted; when a selected student withdraws the best
  waitlisted student is promoted. Details and the locking argument: [ARCHITECTURE.md](ARCHITECTURE.md).

## 5. Project structure

All the Java code is in **one folder**, `src/main/java/com/placewise/` (49 classes). Read it in this order:

```text
START HERE
  Main                 program start: reads the options, opens the storage, starts the terminal or the website
  PlacementManager     everything the program can do, in one place: both front-ends call only this class

THE DATA
  Student, Company     plain classes with getters; they never change after they are made; problems() lists
                       every broken rule; Student.compareTo is the RANKING order
  Application, ApplicationStatus     one student applying to one company, and where it stands
  PlaceWiseException   the one error type (an invalid student/company also carries the list of problems)

THE RULES
  EligibilityRule      interface; CgpaRule, BacklogRule, BranchRule implement it
  EligibilityChecker   runs every rule and keeps every failure -> EligibilityResult
  SortField            the fields a list of students can be sorted by
  Insights             why not eligible (-> Explanation), what-if (-> WhatIfResult), statistics
                       (-> BranchSummary, PlacementSummary)

KEEPING THE DATA
  Storage              interface
  MemoryStorage        maps in memory (--no-db and tests)
  DatabaseStorage      MySQL with plain JDBC: settings, schema, SQL, transactions

FILES
  CsvFile, CsvRow, ImportSummary    reading and writing CSV; refused rows go to rejects.csv
  Report               a table shown as text or written as CSV; builds the four placement reports
  AuditLog             one synchronized line per event; byte-for-byte backup copy

THREADS
  PlacementDrive       the drive: plan, start threads, gate, join, withdrawals, results
  StudentApplicant     producer thread         Recruiter         consumer thread
  BoundedQueue<T>      wait / notifyAll        StartGate         all threads start together
  CompanyBoard         seats + waitlist of one company, one lock each
  WithdrawalWorker, ProgressMonitor (daemon), DriveInvariants (checks the result)
  RaceDemo, SeatAllocator, UnsafeSeatAllocator, SafeSeatAllocator    the race-condition demo
  ThreadLifecycleDemo  the six thread states

THE TWO FRONT-ENDS
  MainMenu, DriveMenu, ReportMenu, ConsoleInput     the terminal version
  WebServer, WebRoutes, Json, Form                  the browser version (--web)
```

```text
build.bat, build.sh              build with the plain JDK (no Maven): target\placewise.jar, target\lib\, tests
lib/                             the MySQL driver (mysql-connector-j + protobuf-java), copied to target\lib\ by the build
lib/test/                        JUnit 5, AssertJ and H2: only for the tests
src/main/resources/schema.sql    same file for MySQL and for H2 (tests)
src/main/resources/web/          the page: index.html, style.css, js/ (one file per screen), fonts/
src/test/java/com/placewise/     17 test classes, a TestData helper and TestRunner (see TEST_EVIDENCE.md)
sample-data/                     50 students, 5 companies, a dirty file for the rejects demo
scripts/                         mysql-setup.sql, loop-concurrency.*, mutation-check.ps1
docs/                            this file, ARCHITECTURE, TEST_EVIDENCE, DEMO_SCRIPT, VIVA_QA, CONTRIBUTIONS
```

**Coding style.** The code is written to be read by first-year students, in the same style as a simple class project:
plain classes with private fields and getters, plain `if` statements and `for` loops, one job per class, and a short
comment on every class and important method. Small result holders (`EligibilityResult`, `Explanation`, ...) simply
use public final fields. Lambdas, streams and generics appear only where the syllabus asks for them, each in one
obvious place listed in section 6.

## 6. Syllabus coverage map

Every row points at real code. Search the class name to find it.

| Syllabus topic | Where it appears |
|---|---|
| **Classes, objects, encapsulation** | `Student`, `Company`, `Application`: private fields, constructors that clean the input, getters |
| **Interface** | `EligibilityRule` (three classes implement it), `Storage` (two classes), `SeatAllocator` (two classes), `Runnable` (`Recruiter`, `StudentApplicant`, `WithdrawalWorker`, `ProgressMonitor`), `Comparable` (`Student`) |
| **Inheritance** | `PlaceWiseException extends RuntimeException`; `ConsoleInput.InputEnded extends RuntimeException`; tests extend `AuditLog`, `MemoryStorage` and `DatabaseStorage` to record or fail on purpose |
| **Polymorphism** | `EligibilityChecker` runs a list of `EligibilityRule`s; `Main` gives `PlacementManager` either a `MemoryStorage` or a `DatabaseStorage` through the `Storage` interface; `RaceDemo` runs the same workload with a safe or an unsafe `SeatAllocator` |
| **Strings, StringBuilder, wrappers** | `CsvFile.parseLine` / `formatLine` (StringBuilder state machine); `Report.toText` (StringBuilder + `String.format`); `Student.normalizeRoll` (trim, toUpperCase); `Explanation.summary`; `Integer.parseInt` / `Long.parseLong` and boxing in `CsvFile`, `ConsoleInput`, `Form` |
| **Exceptions** | `PlaceWiseException` (custom, unchecked, carries a problem list); `try/catch/finally` with commit / rollback in `DatabaseStorage.addStudents`; **multi-catch**: `CsvFile.readStudents` (`IllegalArgumentException \| ArithmeticException \| PlaceWiseException`); try-with-resources on every connection, statement and file; `MainMenu.dispatch` shows any error and carries on |
| **Collections** | `ArrayList` (everywhere); `LinkedList` (`BoundedQueue`); `HashMap` (`CsvFile`, `DatabaseStorage`, `DriveInvariants`); `LinkedHashMap` (`MemoryStorage`, `PlacementDrive` boards, `PlacementSummary.toRows`, every JSON map); `TreeMap` (`MemoryStorage` students, `Insights.branchSummaries`, `Insights.cohortUnlocks`); `HashSet` (`CompanyBoard`, `PlacementManager.importStudents`); `TreeSet` (`Company` branches); `PriorityQueue` and `Iterator` (`CompanyBoard`) |
| **Comparable / Comparator** | `Student implements Comparable<Student>` (natural order = the ranking: `Collections.sort` ranks a list); `SortField.FieldOrder implements Comparator<Student>`; `CompanyBoard.BEST_FIRST` |
| **Threads: lifecycle, join, sleep, daemon** | `ThreadLifecycleDemo` shows all six states; `PlacementDrive.joinAll`; `Thread.sleep` in `ProgressMonitor`; `ProgressMonitor.start` sets `setDaemon(true)` |
| **synchronized, race conditions** | `CompanyBoard` (one lock per company), `SafeSeatAllocator` vs `UnsafeSeatAllocator`, `RaceDemo`, `AuditLog.log`, `MemoryStorage`, `ProgressMonitor` counters; `volatile`: `Application.status`, `ProgressMonitor.running`, `DatabaseStorage.closed`, `ThreadLifecycleDemo.spinning` |
| **wait / notify producer-consumer** | `BoundedQueue<T>` (`put` / `take` / `close`, `while` around `wait()`, `notifyAll()`); `StartGate` |
| **JDBC** | `DatabaseStorage`: `DriverManager`, CRUD with `PreparedStatement` and `ResultSet`, transactions with commit / rollback, `createTables` from `schema.sql`, settings from `db.properties` |
| **Lambdas, functional interfaces** | `EligibilityRule` has one method, so a rule can be a lambda (see `EligibilityTest`); lambdas: `CompanyBoard.BEST_FIRST`, the uncaught-exception handler in `PlacementDrive.newThread`, the `Runnable` that `RaceDemo.pause` returns, the filters in `PlacementManager.eligibleStudents` |
| **Streams** | `filter`: `PlacementManager.eligibleStudents`; `map` + `filter`: `Insights.explainRejections`; `limit` / `skip`: `PlacementManager.top` and `page`. Everywhere else the code uses plain loops on purpose |
| **Generics** | generic class `BoundedQueue<T>`; generic method with a **bounded type**: `Student.isBetween(V value, V min, V max)` with `<V extends Comparable<V>>` |
| **File handling** | **byte streams**: `AuditLog.copy` (`FileInputStream` / `FileOutputStream`); **character streams**: `AuditLog`, `CsvFile` (`FileReader` / `BufferedReader` / `FileWriter`), `Report.write`, `DatabaseStorage.load` (`Properties` + `FileReader`) |

## 7. Known limitations

* **MySQL itself was never exercised** by the author's automated runs (no MySQL credentials were available on the
  build machine). The same `schema.sql` and the same SQL run against H2 in MySQL mode in the tests, and the
  Connector/J driver is on the runtime classpath. Please try `db.properties` once on your own MySQL before the viva.
* CSV: a quoted field cannot contain a line break (one physical line = one record).
* The `applications` table holds the **latest** drive only; running a new drive on stored data replaces it.
* Names beginning with `=`, `+`, `-` or `@` are written to exported CSV as they are; a spreadsheet may treat them as formulas.
* One OS thread per student (capped at 256; with more students each thread submits for several).
* The browser version is for **one presenter on one computer**: no login, localhost only, one request at a time. Its
  page was checked in Chrome only, and it is not meant to be put on a network.

## 8. Extension ideas

Student self-service login, per-company custom rules via the existing `EligibilityRule` interface, application
deadlines, offer acceptance rounds, richer reports (charts), connection pooling.

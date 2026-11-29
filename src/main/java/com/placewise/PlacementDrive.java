package com.placewise;

import java.io.PrintStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * A placement drive with real threads.
 *
 * 1. Plan: a seeded Random picks 1-3 companies per student (plus some deliberate duplicates).
 * 2. Start the recruiter threads (consumers) and student threads (producers). Students wait at a gate.
 * 3. Open the gate: every student submits at the same moment into a shared bounded queue.
 * 4. Join the students, close the queue, join the recruiters (they finish what is left first).
 * 5. Phase 2: some selected students withdraw; the best waiting student takes each freed seat.
 * 6. Always (finally): close the queue, stop the monitor, interrupt and join every thread still alive.
 *
 * The result depends only on the applications, not on which thread was faster.
 */
public class PlacementDrive {

    public static final int DEFAULT_STUDENTS = 200;
    public static final int DEFAULT_COMPANIES = 5;
    public static final int DEFAULT_SEATS = 8;
    public static final int DEFAULT_RECRUITERS = 4;
    public static final long DEFAULT_SEED = 42;
    public static final int QUEUE_CAPACITY = 16;              // small, so producers really have to wait
    public static final int MAX_APPLICATIONS_PER_STUDENT = 3;
    public static final int WITHDRAWAL_PERCENT = 20;
    public static final int DUPLICATE_PERCENT = 10;
    static final int MAX_STUDENT_THREADS = 256;
    private static final long MONITOR_INTERVAL_MILLIS = 200;

    private static final String[] BRANCHES = {"CSE", "IT", "ECE", "ME", "CE"};
    private static final String[] FIRST_NAMES = {"Aarav", "Diya", "Kabir", "Meera", "Rohan", "Sara", "Vikram",
            "Anaya", "Ishaan", "Neha", "Arjun", "Pooja", "Dev", "Riya", "Karan", "Tara"};
    private static final String[] COMPANY_NAMES = {"Acme Tech", "Bluepeak Systems", "Cedar Analytics",
            "Delta Robotics", "Evergreen Cloud", "Fathom Labs", "Granite Finance", "Helix Health"};

    // the settings
    private final List<Student> students;
    private final List<Company> companies;
    private final int recruiters;
    private final long seed;
    private final int queueCapacity;
    private final int maxApplicationsPerStudent;
    private final int withdrawalPercent;
    private final int duplicatePercent;
    private final EligibilityChecker checker;
    private final AuditLog audit;
    private final PrintStream progressOut; // null = print no progress lines

    // the results, filled by run()
    private final List<Application> applications = new ArrayList<>();
    private final Map<Long, CompanyBoard> boards = new LinkedHashMap<>(); // company id -> board, in company order
    private long elapsedMillis;
    private String savedNote = "Generated data: results are shown but not saved";

    public PlacementDrive(List<Student> students, List<Company> companies, int recruiters, long seed,
                          EligibilityChecker checker, AuditLog audit, PrintStream progressOut) {
        this(students, companies, recruiters, seed, QUEUE_CAPACITY, MAX_APPLICATIONS_PER_STUDENT,
                WITHDRAWAL_PERCENT, DUPLICATE_PERCENT, checker, audit, progressOut);
    }

    public PlacementDrive(List<Student> students, List<Company> companies, int recruiters, long seed,
                          int queueCapacity, int maxApplicationsPerStudent, int withdrawalPercent,
                          int duplicatePercent, EligibilityChecker checker, AuditLog audit, PrintStream progressOut) {
        require(recruiters >= 1 && recruiters <= 64, "recruiters must be between 1 and 64");
        require(queueCapacity >= 1, "queue capacity must be at least 1");
        require(maxApplicationsPerStudent >= 1, "applications per student must be at least 1");
        require(withdrawalPercent >= 0 && withdrawalPercent <= 100, "withdrawal percent must be 0..100");
        require(duplicatePercent >= 0 && duplicatePercent <= 100, "duplicate percent must be 0..100");
        Set<Long> ids = new HashSet<>();
        for (Company company : companies) {
            require(ids.add(company.getId()), "Company ids must be distinct"); // add() is false for a repeat
        }
        this.students = new ArrayList<>(students);
        this.companies = new ArrayList<>(companies);
        this.recruiters = recruiters;
        this.seed = seed;
        this.queueCapacity = queueCapacity;
        this.maxApplicationsPerStudent = maxApplicationsPerStudent;
        this.withdrawalPercent = withdrawalPercent;
        this.duplicatePercent = duplicatePercent;
        this.checker = checker;
        this.audit = audit;
        this.progressOut = progressOut;
    }

    /** Checks the numbers a user typed for a drive on generated data. */
    public static void checkSettings(int students, int companies, int seats, int recruiters) {
        require(students >= 1 && students <= 100_000, "students must be between 1 and 100000");
        require(companies >= 1 && companies <= 1_000, "companies must be between 1 and 1000");
        require(seats >= 1 && seats <= 100_000, "seats must be between 1 and 100000");
        require(recruiters >= 1 && recruiters <= 64, "recruiters must be between 1 and 64");
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new IllegalArgumentException(message);
        }
    }

    // ------------------------------------------------------------------ generated data

    /** Students GEN0001, GEN0002, ... with CGPA 5.00 to 10.00; about 70% have no backlogs. */
    public static List<Student> generateStudents(int count, long seed) {
        Random random = new Random(seed);
        List<Student> students = new ArrayList<>();
        for (int i = 1; i <= count; i++) {
            BigDecimal cgpa = BigDecimal.valueOf(500 + 5L * random.nextInt(101), 2); // 5.00 .. 10.00
            int backlogs = 0;
            if (random.nextInt(10) >= 7) {
                backlogs = 1 + random.nextInt(3);
            }
            String name = FIRST_NAMES[random.nextInt(FIRST_NAMES.length)] + " " + (char) ('A' + random.nextInt(26));
            String branch = BRANCHES[random.nextInt(BRANCHES.length)];
            int semester = 1 + random.nextInt(8);
            students.add(new Student(String.format("GEN%04d", i), name, branch, semester, cgpa, backlogs, null));
        }
        return students;
    }

    /** Companies with minimum CGPA 6.00 to 7.50 and 0 to 2 backlogs; half of them take every branch. */
    public static List<Company> generateCompanies(int count, int seatsPerCompany, long seed) {
        Random random = new Random(seed ^ 0x5DEECE66DL);
        List<Company> companies = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            String name = "Company " + (i + 1);
            if (i < COMPANY_NAMES.length) {
                name = COMPANY_NAMES[i];
            }
            Set<String> branches = new HashSet<>();
            if (random.nextBoolean()) {
                int howMany = 2 + random.nextInt(2);
                while (branches.size() < howMany) {
                    branches.add(BRANCHES[random.nextInt(BRANCHES.length)]);
                }
            }
            BigDecimal minCgpa = BigDecimal.valueOf(600 + 25L * random.nextInt(7), 2);
            int maxBacklogs = random.nextInt(3);
            BigDecimal packageLpa = BigDecimal.valueOf(400 + 50L * random.nextInt(53), 2);
            companies.add(new Company(i + 1L, name, minCgpa, maxBacklogs, branches, packageLpa, seatsPerCompany));
        }
        return companies;
    }

    // ------------------------------------------------------------------ the drive

    public void run() {
        long startNanos = System.nanoTime();
        for (Company company : companies) {
            boards.put(company.getId(), new CompanyBoard(company));
        }
        List<List<Application>> plans = buildPlans(); // one list of applications per student thread
        for (List<Application> plan : plans) {
            applications.addAll(plan);
        }
        BoundedQueue<Application> queue = new BoundedQueue<>(queueCapacity);
        ProgressMonitor progress = new ProgressMonitor(progressOut, queue, applications.size(), MONITOR_INTERVAL_MILLIS);
        StartGate gate = new StartGate();
        List<PlaceWiseException> failures = Collections.synchronizedList(new ArrayList<>());
        List<Thread> threads = new ArrayList<>(); // every thread we start, so the finally block can stop them all
        boolean interrupted = false;
        try {
            List<Thread> recruiterThreads = new ArrayList<>();
            for (int i = 1; i <= recruiters; i++) {
                Recruiter task = new Recruiter(queue, boards, checker, audit, progress);
                recruiterThreads.add(newThread(task, "recruiter-" + i, failures, queue));
            }
            List<Thread> studentThreads = new ArrayList<>();
            for (int i = 0; i < plans.size(); i++) {
                StudentApplicant task = new StudentApplicant(plans.get(i), queue, audit, progress, gate);
                studentThreads.add(newThread(task, "student-" + (i + 1), failures, queue));
            }
            threads.addAll(recruiterThreads);
            threads.addAll(studentThreads);
            startAll(recruiterThreads);
            startAll(studentThreads);
            if (progressOut != null) {
                progress.start();
            }
            gate.open();                  // "go!": all student threads submit at the same moment
            joinAll(studentThreads);      // wait until every producer has finished ...
            queue.close();                // ... then tell the consumers to empty the queue and stop
            joinAll(recruiterThreads);
            throwIfFailed(failures);
            runWithdrawals(failures, queue);
            throwIfFailed(failures);
        } catch (InterruptedException e) {
            interrupted = true;
            throw new PlaceWiseException("The drive was interrupted", e);
        } finally {
            shutDown(queue, progress, threads);
            if (interrupted) {
                Thread.currentThread().interrupt(); // restored only after the clean-up (join needs a clear flag)
            }
        }
        elapsedMillis = (System.nanoTime() - startNanos) / 1_000_000;
    }

    private List<List<Application>> buildPlans() {
        List<List<Application>> plans = new ArrayList<>();
        if (students.isEmpty() || companies.isEmpty()) {
            return plans;
        }
        int threadCount = Math.min(students.size(), MAX_STUDENT_THREADS); // more students: a thread does several
        for (int i = 0; i < threadCount; i++) {
            plans.add(new ArrayList<>());
        }
        int maxPerStudent = Math.min(maxApplicationsPerStudent, companies.size());
        for (int i = 0; i < students.size(); i++) {
            Random random = new Random(seed * 1_000_003L + i);
            List<Company> shuffled = new ArrayList<>(companies);
            Collections.shuffle(shuffled, random);
            List<Application> mine = plans.get(i % threadCount);
            int count = 1 + random.nextInt(maxPerStudent);
            for (int c = 0; c < count; c++) {
                mine.add(new Application(students.get(i), shuffled.get(c)));
            }
            if (random.nextInt(100) < duplicatePercent) {
                mine.add(new Application(students.get(i), shuffled.get(0))); // deliberate duplicate
            }
        }
        return plans;
    }

    private void runWithdrawals(List<PlaceWiseException> failures, BoundedQueue<Application> queue)
            throws InterruptedException {
        Random random = new Random(seed ^ 0x9E3779B97F4A7C15L);
        List<Application> chosen = new ArrayList<>();
        for (CompanyBoard board : boards.values()) {
            for (Application application : board.getSelected()) { // best first: always the same order
                if (random.nextInt(100) < withdrawalPercent) {
                    chosen.add(application);
                }
            }
        }
        int workerCount = Math.min(recruiters, chosen.size());
        List<List<Application>> slices = new ArrayList<>();
        for (int w = 0; w < workerCount; w++) {
            slices.add(new ArrayList<>());
        }
        for (int i = 0; i < chosen.size(); i++) {
            slices.get(i % workerCount).add(chosen.get(i));
        }
        List<Thread> workers = new ArrayList<>();
        for (int w = 0; w < workerCount; w++) {
            WithdrawalWorker task = new WithdrawalWorker(slices.get(w), boards, audit);
            workers.add(newThread(task, "withdraw-" + (w + 1), failures, queue));
        }
        startAll(workers);
        joinAll(workers);
    }

    /** A thread that reports a crash instead of dying silently, and wakes everyone blocked on the queue. */
    private static Thread newThread(Runnable task, String name, List<PlaceWiseException> failures,
                                    BoundedQueue<Application> queue) {
        Thread thread = new Thread(task, name);
        thread.setUncaughtExceptionHandler((t, error) -> {
            failures.add(new PlaceWiseException("Thread " + t.getName() + " failed", error));
            queue.close(); // so the whole drive can unwind instead of waiting forever
        });
        return thread;
    }

    private static void startAll(List<Thread> threads) {
        for (Thread thread : threads) {
            thread.start();
        }
    }

    private static void joinAll(List<Thread> threads) throws InterruptedException {
        for (Thread thread : threads) {
            thread.join();
        }
    }

    private static void throwIfFailed(List<PlaceWiseException> failures) {
        if (!failures.isEmpty()) {
            throw failures.get(0);
        }
    }

    private static void shutDown(BoundedQueue<Application> queue, ProgressMonitor progress, List<Thread> threads) {
        queue.close();
        try {
            progress.stop();
            for (Thread thread : threads) {
                thread.interrupt(); // a thread that has already finished simply ignores this
                thread.join();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt(); // interrupted again while cleaning up: keep the flag for our caller
        }
    }

    // ------------------------------------------------------------------ results

    public List<Application> getApplications() {
        return applications;
    }

    /** The boards in company order. */
    public List<CompanyBoard> getBoards() {
        return new ArrayList<>(boards.values());
    }

    public int getRecruiters() {
        return recruiters;
    }

    public long getElapsedMillis() {
        return elapsedMillis;
    }

    public String getSavedNote() {
        return savedNote;
    }

    public void setSavedNote(String savedNote) {
        this.savedNote = savedNote;
    }

    public long count(ApplicationStatus status) {
        long count = 0;
        for (Application application : applications) {
            if (application.getStatus() == status) {
                count++;
            }
        }
        return count;
    }

    /** Students with at least one seat (a Set ignores repeats: two offers = one placed student). */
    public long placedStudents() {
        Set<String> placed = new HashSet<>();
        for (Application application : applications) {
            if (application.getStatus() == ApplicationStatus.SELECTED) {
                placed.add(application.getStudent().getRollNo());
            }
        }
        return placed.size();
    }

    /** What must always be true after a drive; an empty list means the drive was correct. */
    public List<String> checkInvariants() {
        return DriveInvariants.check(this, checker);
    }

    public List<String> summaryLines() {
        List<String> lines = new ArrayList<>();
        for (CompanyBoard board : boards.values()) {
            Company company = board.getCompany();
            lines.add(String.format("%-20s seats %3d | selected %3d | waitlisted %3d", company.getName(),
                    company.getSeats(), board.getSelected().size(), board.getWaitlisted().size()));
        }
        lines.add("Applications: " + applications.size() + " (selected " + count(ApplicationStatus.SELECTED)
                + ", waitlisted " + count(ApplicationStatus.WAITLISTED) + ", rejected "
                + count(ApplicationStatus.REJECTED) + ", withdrawn " + count(ApplicationStatus.WITHDRAWN) + ")");
        lines.add("Students placed: " + placedStudents() + " | time: " + elapsedMillis + " ms");
        return lines;
    }
}

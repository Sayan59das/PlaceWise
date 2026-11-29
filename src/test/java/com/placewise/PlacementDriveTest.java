package com.placewise;

import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.RepetitionInfo;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Whole placement drives with real threads, checked against what the result must always be. */
@Tag("concurrency")
class PlacementDriveTest {

    private static final EligibilityChecker CHECKER = new EligibilityChecker();

    static PlacementDrive drive(int students, int companies, int seats, int recruiters, long seed, int queue,
                                int perStudent, int withdrawal, int duplicate, AuditLog audit) {
        PlacementDrive drive = new PlacementDrive(PlacementDrive.generateStudents(students, seed),
                PlacementDrive.generateCompanies(companies, seats, seed), recruiters, seed, queue, perStudent,
                withdrawal, duplicate, CHECKER, audit, null);
        drive.run();
        return drive;
    }

    /** A drive with the default settings (200 students, 5 companies of 8 seats, 4 recruiters). */
    static PlacementDrive defaultDrive(long seed, AuditLog audit) {
        return drive(200, 5, 8, 4, seed, 16, 3, 20, 10, audit);
    }

    /** Records every audit line in memory instead of writing a file. */
    static class RecordingAudit extends AuditLog {
        final List<String> lines = Collections.synchronizedList(new ArrayList<>());

        @Override
        public void log(String event, String message) {
            lines.add(event + "|" + Thread.currentThread().getName() + "|" + message);
        }

        long count(String event) {
            long count = 0;
            synchronized (lines) {
                for (String line : lines) {
                    if (line.startsWith(event + "|")) {
                        count++;
                    }
                }
            }
            return count;
        }
    }

    /**
     * Checks the invariants AND that every board holds exactly the naive answer: sort the eligible,
     * not-withdrawn applicants of the company and give the seats to the first ones.
     */
    private static void assertCorrect(PlacementDrive drive) {
        assertThat(drive.checkInvariants()).as("invariant violations").isEmpty();
        for (CompanyBoard board : drive.getBoards()) {
            Company company = board.getCompany();
            Set<String> withdrawn = new HashSet<>();
            for (Application a : drive.getApplications()) {
                if (a.getCompany() == company && a.getStatus() == ApplicationStatus.WITHDRAWN) {
                    withdrawn.add(a.getStudent().getRollNo());
                }
            }
            Set<String> seen = new HashSet<>();
            List<Student> pool = new ArrayList<>();
            for (Application a : drive.getApplications()) {
                Student s = a.getStudent();
                if (a.getCompany() == company && CHECKER.isEligible(s, company)
                        && !withdrawn.contains(s.getRollNo()) && seen.add(s.getRollNo())) {
                    pool.add(s);
                }
            }
            Collections.sort(pool);
            Set<String> selected = new TreeSet<>();
            Set<String> waiting = new TreeSet<>();
            for (int i = 0; i < pool.size(); i++) {
                if (i < company.getSeats()) {
                    selected.add(pool.get(i).getRollNo());
                } else {
                    waiting.add(pool.get(i).getRollNo());
                }
            }
            assertThat(CompanyBoardTest.rolls(board.getSelected())).as("selected at %s", company.getName())
                    .isEqualTo(selected);
            assertThat(CompanyBoardTest.rolls(board.getWaitlisted())).as("waitlisted at %s", company.getName())
                    .isEqualTo(waiting);
        }
    }

    @RepeatedTest(50)
    @Timeout(30)
    void twoHundredStudentsFiveCompaniesFourRecruitersKeepEveryInvariant(RepetitionInfo info) {
        PlacementDrive drive = defaultDrive(info.getCurrentRepetition(), AuditLog.none());
        assertThat(drive.getBoards()).hasSize(5);
        assertThat(drive.getApplications()).isNotEmpty();
        assertCorrect(drive);
        for (CompanyBoard board : drive.getBoards()) {
            assertThat(board.getSelected().size()).isLessThanOrEqualTo(8);
        }
        long total = 0;
        for (ApplicationStatus status : ApplicationStatus.values()) {
            if (status != ApplicationStatus.APPLIED) {
                total += drive.count(status);
            }
        }
        assertThat(drive.count(ApplicationStatus.APPLIED)).isZero();
        assertThat(total).isEqualTo(drive.getApplications().size());
    }

    @Test
    void theDefaultDemoGivesTheDocumentedNumbers() {
        PlacementDrive drive = defaultDrive(42, AuditLog.none());
        assertThat(drive.getApplications()).hasSize(426);
        assertThat(drive.count(ApplicationStatus.SELECTED)).isEqualTo(40);
        assertThat(drive.count(ApplicationStatus.WAITLISTED)).isEqualTo(104);
        assertThat(drive.count(ApplicationStatus.REJECTED)).isEqualTo(276);
        assertThat(drive.count(ApplicationStatus.WITHDRAWN)).isEqualTo(6);
        assertThat(drive.placedStudents()).isEqualTo(33);
    }

    @Test
    @Timeout(60)
    void theSameSeedGivesTheSameOutcomeEvenThoughThreadTimingDiffers() {
        Map<String, String> first = signature(defaultDrive(99, AuditLog.none()));
        for (int run = 0; run < 10; run++) {
            assertThat(signature(defaultDrive(99, AuditLog.none()))).isEqualTo(first);
        }
    }

    /** student@company -> final status (the live application wins over a rejected duplicate). */
    private static Map<String, String> signature(PlacementDrive drive) {
        Map<String, String> signature = new TreeMap<>();
        for (Application a : drive.getApplications()) {
            String key = a.getStudent().getRollNo() + "@" + a.getCompany().getName();
            String old = signature.get(key);
            if (old == null || old.equals("REJECTED")) {
                signature.put(key, a.getStatus().name());
            }
        }
        return signature;
    }

    @Test
    @Timeout(60)
    void everyWithdrawalOfASelectedStudentPromotesSomeoneFromTheWaitlist() {
        PlacementDrive drive = drive(120, 3, 5, 4, 5L, 8, 3, 100, 0, AuditLog.none());
        assertCorrect(drive);
        assertThat(drive.count(ApplicationStatus.WITHDRAWN)).isEqualTo(15); // all 3 x 5 first-round winners left
        for (CompanyBoard board : drive.getBoards()) {
            assertThat(board.getSelected()).hasSize(5); // refilled from the waitlist
            for (Application a : board.getSelected()) {
                assertThat(a.getStatus()).isEqualTo(ApplicationStatus.SELECTED);
            }
        }
    }

    @Test
    @Timeout(60)
    void withNoWithdrawalsNobodyIsWithdrawn() {
        PlacementDrive drive = drive(150, 4, 6, 3, 8L, 4, 2, 0, 20, AuditLog.none());
        assertCorrect(drive);
        assertThat(drive.count(ApplicationStatus.WITHDRAWN)).isZero();
    }

    @Test
    @Timeout(60)
    void duplicateApplicationsAreRejectedAndNeverSelectedTwice() {
        PlacementDrive drive = drive(100, 3, 10, 4, 3L, 8, 3, 0, 100, AuditLog.none());
        assertCorrect(drive);
        long eligibleRejected = 0;
        for (Application a : drive.getApplications()) {
            if (a.getStatus() == ApplicationStatus.REJECTED && CHECKER.isEligible(a.getStudent(), a.getCompany())) {
                eligibleRejected++;
            }
        }
        assertThat(eligibleRejected).as("eligible but rejected = duplicates").isPositive();
    }

    @Test
    @Timeout(60)
    void aQueueOfOneAndASingleRecruiterStillFinish() {
        assertCorrect(drive(80, 3, 4, 1, 1L, 1, 3, 30, 10, AuditLog.none()));
    }

    @Test
    @Timeout(60)
    void manyRecruitersAndMoreStudentsThanThreadsStillAgreeWithTheNaiveAnswer() {
        PlacementDrive drive = drive(700, 6, 12, 32, 77L, 64, 4, 25, 10, AuditLog.none());
        assertCorrect(drive);
        assertThat(PlacementDrive.MAX_STUDENT_THREADS).isLessThan(700);
    }

    @Test
    @Timeout(60)
    void aSingleStudentAndCompanyWorks() {
        PlacementDrive drive = drive(1, 1, 1, 1, 4L, 1, 1, 0, 0, AuditLog.none());
        assertCorrect(drive);
        assertThat(drive.getApplications()).hasSize(1);
    }

    @Test
    @Timeout(30)
    void noStudentsOrNoCompaniesIsAnEmptyButValidResult() {
        PlacementDrive none = new PlacementDrive(List.of(), List.of(), 4, 42, CHECKER, AuditLog.none(), null);
        none.run();
        assertThat(none.getApplications()).isEmpty();
        List<String> lines = none.summaryLines();
        assertThat(lines.get(lines.size() - 2)).contains("Applications: 0");
        PlacementDrive noCompanies = new PlacementDrive(PlacementDrive.generateStudents(5, 1), List.of(), 4, 42,
                CHECKER, AuditLog.none(), null);
        noCompanies.run();
        assertThat(noCompanies.getApplications()).isEmpty();
    }

    @Test
    void companyIdsMustBeDistinct() {
        Company a = PlacementDrive.generateCompanies(1, 3, 1).get(0);
        assertThatThrownBy(() -> new PlacementDrive(List.of(), List.of(a, a), 4, 42, CHECKER, AuditLog.none(), null))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Company ids must be distinct");
    }

    @ParameterizedTest
    @CsvSource({"0,5,1,1", "100001,5,1,1", "1,0,1,1", "1,1001,1,1", "1,1,0,1", "1,1,100001,1", "1,1,1,0", "1,1,1,65"})
    void invalidGeneratedSettingsAreRefused(int students, int companies, int seats, int recruiters) {
        assertThatThrownBy(() -> PlacementDrive.checkSettings(students, companies, seats, recruiters))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("must be between");
    }

    @ParameterizedTest
    @CsvSource({"0,16,3,20,10", "65,16,3,20,10", "4,0,3,20,10", "4,16,0,20,10", "4,16,3,101,10", "4,16,3,-1,10",
            "4,16,3,20,101", "4,16,3,20,-1"})
    void invalidDriveSettingsAreRefused(int recruiters, int queue, int perStudent, int withdrawal, int duplicate) {
        assertThatThrownBy(() -> new PlacementDrive(List.of(), List.of(), recruiters, 1L, queue, perStudent, withdrawal,
                duplicate, CHECKER, AuditLog.none(), null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @Timeout(60)
    void theAuditLogRecordsEveryStepWithTheRightThreadNames() {
        RecordingAudit audit = new RecordingAudit();
        PlacementDrive drive = defaultDrive(12, audit);
        int applications = drive.getApplications().size();
        assertThat(audit.count(AuditLog.APPLICATION)).isEqualTo(applications);
        assertThat(audit.count(AuditLog.ELIGIBILITY_CHECK)).isEqualTo(applications);
        assertThat(audit.count(AuditLog.WITHDRAWN)).isEqualTo(drive.count(ApplicationStatus.WITHDRAWN));
        assertThat(audit.count(AuditLog.SELECTED)).isGreaterThanOrEqualTo(drive.count(ApplicationStatus.SELECTED));
        Set<String> names = new TreeSet<>();
        synchronized (audit.lines) {
            for (String line : audit.lines) {
                names.add(line.split("\\|")[1]);
            }
        }
        assertThat(names).anyMatch(n -> n.startsWith("student-")).anyMatch(n -> n.startsWith("recruiter-"));
        assertThat(names).allMatch(n -> n.startsWith("student-") || n.startsWith("recruiter-")
                || n.startsWith("withdraw-"));
    }

    @Test
    @Timeout(60)
    void aFailingRecruiterAbortsTheDriveCleanlyWithoutHangingOrLeakingThreads() {
        AuditLog bomb = new AuditLog() {
            @Override
            public void log(String event, String message) {
                if (event.equals(AuditLog.SELECTED)) {
                    throw new IllegalStateException("audit down");
                }
            }
        };
        assertThatThrownBy(() -> defaultDrive(42, bomb)).isInstanceOf(PlaceWiseException.class)
                .hasMessageContaining("failed").hasRootCauseMessage("audit down");
        assertNoWorkerThreadsAlive();
    }

    @Test
    @Timeout(60)
    void aFailingStudentThreadAbortsTheDriveCleanlyToo() {
        AuditLog bomb = new AuditLog() {
            @Override
            public void log(String event, String message) {
                if (event.equals(AuditLog.APPLICATION)) {
                    throw new IllegalStateException("cannot log applications");
                }
            }
        };
        assertThatThrownBy(() -> defaultDrive(42, bomb)).isInstanceOf(PlaceWiseException.class);
        assertNoWorkerThreadsAlive();
    }

    private static boolean driveThreadAlive() {
        for (Thread t : Thread.getAllStackTraces().keySet()) {
            String name = t.getName();
            if (t.isAlive() && (name.startsWith("recruiter-") || name.startsWith("student-")
                    || name.startsWith("withdraw-") || name.equals("progress-monitor"))) {
                return true;
            }
        }
        return false;
    }

    private static void assertNoWorkerThreadsAlive() {
        long deadline = System.nanoTime() + 10_000_000_000L;
        while (driveThreadAlive()) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("drive threads are still alive");
            }
            TestData.sleepOneMillisecond();
        }
    }

    @Test
    @Timeout(60)
    void interruptingTheCallerStopsTheDriveAndKeepsTheInterruptFlag() {
        AuditLog slow = new AuditLog() {
            @Override
            public void log(String event, String message) {
                try {
                    Thread.sleep(2);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        };
        List<Throwable> thrown = Collections.synchronizedList(new ArrayList<>());
        List<Boolean> flagAfter = Collections.synchronizedList(new ArrayList<>());
        Thread driver = new Thread(() -> {
            try {
                drive(300, 5, 8, 2, 1L, 2, 3, 20, 10, slow);
            } catch (Throwable t) {
                thrown.add(t);
            }
            flagAfter.add(Thread.currentThread().isInterrupted());
        }, "driver");
        driver.start();
        long deadline = System.nanoTime() + 10_000_000_000L;
        while (!driveThreadAlive()) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("the drive never started");
            }
            TestData.sleepOneMillisecond();
        }
        driver.interrupt();
        TestData.awaitFinished(driver);
        assertThat(thrown).hasSize(1);
        assertThat(thrown.get(0)).isInstanceOf(PlaceWiseException.class).hasMessage("The drive was interrupted")
                .hasCauseInstanceOf(InterruptedException.class);
        assertThat(flagAfter).as("interrupt flag restored for the caller").containsExactly(true);
        assertNoWorkerThreadsAlive();
    }

    @Test
    @Timeout(30)
    void theProgressMonitorIsADaemonThatPrintsAndStopsOnRequest() throws InterruptedException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        PrintStream out = new PrintStream(bytes, true);
        ProgressMonitor monitor = new ProgressMonitor(out, new BoundedQueue<>(4), 9, 5);
        monitor.submitted();
        monitor.submitted();
        monitor.processed();
        Thread thread = monitor.start();
        assertThat(thread.isDaemon()).as("daemon threads do not keep the JVM alive").isTrue();
        long deadline = System.nanoTime() + 10_000_000_000L;
        while (bytes.size() == 0) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("no progress line");
            }
            TestData.sleepOneMillisecond();
        }
        monitor.stop();
        assertThat(thread.isAlive()).isFalse();
        assertThat(bytes.toString()).contains("[progress] submitted 2, processed 1 of 9 applications, queue 0/4");
        assertThat(monitor.getSubmitted()).isEqualTo(2);
        assertThat(monitor.getProcessed()).isEqualTo(1);
    }

    @Test
    @Timeout(30)
    void aDriveWithAProgressStreamStillCompletesAndLeavesNoMonitorBehind() {
        PrintStream sink = new PrintStream(new ByteArrayOutputStream(), true);
        PlacementDrive drive = new PlacementDrive(PlacementDrive.generateStudents(50, 2),
                PlacementDrive.generateCompanies(3, 4, 2), 4, 42, CHECKER, AuditLog.none(), sink);
        drive.run();
        assertThat(drive.checkInvariants()).isEmpty();
        assertNoWorkerThreadsAlive();
    }

    @Test
    void summaryLinesDescribeEachCompanyAndTheTotals() {
        PlacementDrive drive = defaultDrive(3, AuditLog.none());
        List<String> lines = drive.summaryLines();
        assertThat(lines).hasSize(drive.getBoards().size() + 2);
        assertThat(lines.get(0)).startsWith("Acme Tech            seats   8 | selected   8 | waitlisted ");
        assertThat(lines.get(lines.size() - 1)).startsWith("Students placed: " + drive.placedStudents() + " | time: ");
        Set<String> placed = new HashSet<>();
        for (Application a : drive.getApplications()) {
            if (a.getStatus() == ApplicationStatus.SELECTED) {
                placed.add(a.getStudent().getRollNo());
            }
        }
        assertThat(drive.placedStudents()).isEqualTo(placed.size());
        assertThat(drive.getRecruiters()).isEqualTo(4);
    }
}

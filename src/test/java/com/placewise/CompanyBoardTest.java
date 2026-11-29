package com.placewise;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;

import static com.placewise.TestData.company;
import static com.placewise.TestData.student;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Timeout(60)
class CompanyBoardTest {

    private final Company acme = company(1, "Acme", "6.00", 5, 2);
    private final CompanyBoard board = new CompanyBoard(acme);

    private Application app(String roll, String cgpa) {
        return new Application(student(roll, cgpa, 0), acme);
    }

    private static List<String> events(List<CompanyBoard.Decision> decisions) {
        List<String> events = new ArrayList<>();
        for (CompanyBoard.Decision decision : decisions) {
            events.add(decision.event);
        }
        return events;
    }

    static Set<String> rolls(List<Application> applications) {
        Set<String> rolls = new TreeSet<>();
        for (Application application : applications) {
            rolls.add(application.getStudent().getRollNo());
        }
        return rolls;
    }

    /** The roll numbers of the best n students. */
    private static Set<String> topRolls(List<Student> students, int n) {
        List<Student> sorted = new ArrayList<>(students);
        Collections.sort(sorted);
        return rolls(applicationsOf(sorted.subList(0, n)));
    }

    private static List<Application> applicationsOf(List<Student> students) {
        List<Application> list = new ArrayList<>();
        for (Student s : students) {
            list.add(new Application(s, company(9, "X", "0", 9, 1)));
        }
        return list;
    }

    @Test
    void freeSeatsAreTakenFirstComeFirstServed() {
        Application a = app("A", "7.00");
        Application b = app("B", "8.00");
        assertThat(events(board.admit(a))).containsExactly("SELECTED");
        assertThat(events(board.admit(b))).containsExactly("SELECTED");
        assertThat(a.getStatus()).isEqualTo(ApplicationStatus.SELECTED);
        assertThat(board.selectedCount()).isEqualTo(2);
    }

    @Test
    void aWorseApplicantAfterTheSeatsAreFullIsWaitlisted() {
        board.admit(app("A", "9.00"));
        board.admit(app("B", "8.00"));
        Application late = app("C", "7.00");
        List<CompanyBoard.Decision> decisions = board.admit(late);
        assertThat(events(decisions)).containsExactly("WAITLISTED");
        assertThat(decisions.get(0).message).isEqualTo("C -> Acme: all seats held by better-ranked students");
        assertThat(late.getStatus()).isEqualTo(ApplicationStatus.WAITLISTED);
        assertThat(board.getWaitlisted()).containsExactly(late);
    }

    @Test
    void aBetterApplicantDisplacesTheWorstSelectedOne() {
        Application worst = app("A", "7.00");
        Application mid = app("B", "8.00");
        board.admit(worst);
        board.admit(mid);
        Application star = app("C", "9.00");
        List<CompanyBoard.Decision> decisions = board.admit(star);
        assertThat(events(decisions)).containsExactly("WAITLISTED", "SELECTED");
        assertThat(decisions.get(0).message).isEqualTo("A -> Acme: displaced by better-ranked C");
        assertThat(decisions.get(1).message).isEqualTo("C -> Acme: outranks A");
        assertThat(worst.getStatus()).isEqualTo(ApplicationStatus.WAITLISTED);
        assertThat(star.getStatus()).isEqualTo(ApplicationStatus.SELECTED);
        assertThat(board.getSelected()).containsExactly(star, mid); // best first
    }

    @Test
    void anEqualOrWorseNewcomerNeverDisplacesAnIncumbent() {
        board.admit(app("A", "8.00"));
        board.admit(app("B", "8.00"));
        Application tieButLaterRoll = app("C", "8.00");
        board.admit(tieButLaterRoll);
        assertThat(tieButLaterRoll.getStatus()).isEqualTo(ApplicationStatus.WAITLISTED);
    }

    @Test
    void theOutcomeDoesNotDependOnArrivalOrder() {
        List<Student> students = new ArrayList<>();
        Random random = new Random(1);
        for (int i = 0; i < 30; i++) {
            students.add(student("R" + String.format("%02d", i), "6." + (10 + random.nextInt(8) * 5), random.nextInt(3)));
        }
        Company c = company(1, "Acme", "6.00", 5, 7);
        Set<String> expected = topRolls(students, 7);
        for (int round = 0; round < 100; round++) {
            List<Student> shuffled = new ArrayList<>(students);
            Collections.shuffle(shuffled, new Random(round));
            CompanyBoard fresh = new CompanyBoard(c);
            for (Student s : shuffled) {
                fresh.admit(new Application(s, c));
            }
            assertThat(rolls(fresh.getSelected())).isEqualTo(expected);
            assertThat(fresh.getWaitlisted()).hasSize(23);
        }
    }

    @Test
    void aWithdrawalPromotesTheBestWaitlistedApplicant() {
        Application a = app("A", "9.00");
        Application b = app("B", "8.00");
        Application c = app("C", "7.50");
        Application d = app("D", "7.00");
        for (Application application : List.of(a, b, c, d)) {
            board.admit(application);
        }
        List<CompanyBoard.Decision> decisions = board.withdraw(a);
        assertThat(events(decisions)).containsExactly("WITHDRAWN", "SELECTED");
        assertThat(decisions.get(1).message).isEqualTo("C -> Acme: promoted from waitlist after withdrawal by A");
        assertThat(a.getStatus()).isEqualTo(ApplicationStatus.WITHDRAWN);
        assertThat(c.getStatus()).isEqualTo(ApplicationStatus.SELECTED);
        assertThat(d.getStatus()).isEqualTo(ApplicationStatus.WAITLISTED);
        assertThat(board.selectedCount()).isEqualTo(2);
    }

    @Test
    void withdrawingWithNoWaitlistJustFreesTheSeat() {
        Application a = app("A", "9.00");
        board.admit(a);
        assertThat(events(board.withdraw(a))).containsExactly("WITHDRAWN");
        assertThat(board.selectedCount()).isZero();
        Application late = app("B", "5.00");
        board.admit(late);
        assertThat(late.getStatus()).isEqualTo(ApplicationStatus.SELECTED); // the freed seat is usable again
    }

    @Test
    void aWaitlistedStudentMayLeaveTheWaitlist() {
        Application a = app("A", "9.00");
        Application b = app("B", "8.00");
        Application c = app("C", "7.00");
        for (Application application : List.of(a, b, c)) {
            board.admit(application);
        }
        List<CompanyBoard.Decision> decisions = board.withdraw(c);
        assertThat(events(decisions)).containsExactly("WITHDRAWN");
        assertThat(decisions.get(0).message).isEqualTo("C -> Acme: left the waitlist");
        assertThat(c.getStatus()).isEqualTo(ApplicationStatus.WITHDRAWN);
        assertThat(board.getWaitlisted()).isEmpty();
        assertThat(board.selectedCount()).isEqualTo(2);
    }

    @Test
    void withdrawingSomeoneWhoHoldsNothingChangesNothing() {
        Application stranger = app("Z", "9.00");
        assertThat(board.withdraw(stranger)).isEmpty();
        assertThat(stranger.getStatus()).isEqualTo(ApplicationStatus.APPLIED);
        Application a = app("A", "8.00");
        board.admit(a);
        board.withdraw(a);
        assertThat(board.withdraw(a)).isEmpty(); // withdrawing the same application twice does nothing
    }

    @Test
    void aSecondApplicationFromTheSameStudentIsRejectedAsDuplicate() {
        Application first = app("A", "9.00");
        Application second = app("A", "9.00");
        board.admit(first);
        List<CompanyBoard.Decision> decisions = board.admit(second);
        assertThat(events(decisions)).containsExactly("REJECTED");
        assertThat(decisions.get(0).message).isEqualTo("A -> Acme: duplicate application");
        assertThat(second.getStatus()).isEqualTo(ApplicationStatus.REJECTED);
        assertThat(first.getStatus()).isEqualTo(ApplicationStatus.SELECTED);
        assertThat(board.selectedCount()).isEqualTo(1);
    }

    @Test
    void anApplicationForAnotherCompanyIsRefused() {
        Application wrong = new Application(student("A", "9", 0), company(2, "Other", "6", 5, 1));
        assertThatThrownBy(() -> board.admit(wrong)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("another company");
    }

    @Test
    void aCompanyWithNoSeatsOnlyWaitlists() {
        Company none = company(3, "Empty", "6", 5, 0);
        CompanyBoard empty = new CompanyBoard(none);
        assertThat(events(empty.admit(new Application(student("A", "9", 0), none)))).containsExactly("WAITLISTED");
        assertThat(empty.selectedCount()).isZero();
        assertThat(empty.getCompany().getName()).isEqualTo("Empty");
    }

    @Tag("concurrency")
    @Test
    void eightThreadsAdmittingAtOnceStillGiveExactlyTheTopRankedSeatHolders() throws InterruptedException {
        Company c = company(1, "Acme", "0", 9, 25);
        CompanyBoard shared = new CompanyBoard(c);
        List<Student> students = new ArrayList<>();
        for (int i = 0; i < 4_000; i++) {
            String hundredths = String.valueOf(i % 100);
            if (i % 100 < 10) {
                hundredths = "0" + hundredths;
            }
            students.add(student("S" + String.format("%04d", i), "5." + hundredths, i % 3));
        }
        List<Thread> threads = new ArrayList<>();
        for (int t = 0; t < 8; t++) {
            int id = t;
            Thread thread = new Thread(() -> {
                for (int i = id; i < students.size(); i += 8) {
                    shared.admit(new Application(students.get(i), c));
                }
            }, "admit-" + t);
            threads.add(thread);
        }
        for (Thread thread : threads) {
            thread.start();
        }
        for (Thread thread : threads) {
            thread.join();
        }
        assertThat(rolls(shared.getSelected())).isEqualTo(topRolls(students, 25));
        assertThat(shared.getSelected()).hasSize(25);
        assertThat(shared.getWaitlisted()).hasSize(3_975);
    }
}

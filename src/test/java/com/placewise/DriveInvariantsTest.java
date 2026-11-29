package com.placewise;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.placewise.TestData.company;
import static com.placewise.TestData.student;
import static org.assertj.core.api.Assertions.assertThat;

/** The invariant checker must catch every kind of broken drive result. */
class DriveInvariantsTest {

    private static final EligibilityChecker CHECKER = new EligibilityChecker();

    private final Company acme = company(1, "Acme", "7.00", 0, 2);
    private final Student top = student("A", "9.50", 0);
    private final Student mid = student("B", "8.50", 0);
    private final Student low = student("C", "7.50", 0);
    private final Student weak = student("D", "5.00", 0);

    private Application app(Student s, ApplicationStatus status) {
        return new Application(s, acme, status);
    }

    private List<String> violations(List<Application> applications, List<Application> selected,
                                    List<Application> waitlisted) {
        Map<Company, List<Application>> selectedMap = new LinkedHashMap<>();
        selectedMap.put(acme, selected);
        Map<Company, List<Application>> waitlistedMap = new LinkedHashMap<>();
        waitlistedMap.put(acme, waitlisted);
        return DriveInvariants.check(applications, selectedMap, waitlistedMap, CHECKER);
    }

    @Test
    void aCorrectResultHasNoViolations() {
        Application a = app(top, ApplicationStatus.SELECTED);
        Application b = app(mid, ApplicationStatus.SELECTED);
        Application c = app(low, ApplicationStatus.WAITLISTED);
        Application d = app(weak, ApplicationStatus.REJECTED);
        assertThat(violations(List.of(a, b, c, d), List.of(a, b), List.of(c))).isEmpty();
    }

    @Test
    void detectsMoreSelectedThanSeats() {
        Application a = app(top, ApplicationStatus.SELECTED);
        Application b = app(mid, ApplicationStatus.SELECTED);
        Application c = app(low, ApplicationStatus.SELECTED);
        assertThat(violations(List.of(a, b, c), List.of(a, b, c), List.of()))
                .contains("Acme: 3 selected but only 2 seats");
    }

    @Test
    void detectsAFreeSeatWhileSomeoneIsWaitlisted() {
        Application a = app(top, ApplicationStatus.SELECTED);
        Application c = app(low, ApplicationStatus.WAITLISTED);
        assertThat(violations(List.of(a, c), List.of(a), List.of(c)))
                .contains("Acme: has a free seat while students are waitlisted");
    }

    @Test
    void detectsAWaitlistedStudentWhoOutranksASelectedOne() {
        Application a = app(low, ApplicationStatus.SELECTED);
        Application b = app(mid, ApplicationStatus.SELECTED);
        Application c = app(top, ApplicationStatus.WAITLISTED);
        assertThat(violations(List.of(a, b, c), List.of(b, a), List.of(c)))
                .contains("Acme: waitlisted A outranks selected C");
    }

    @Test
    void detectsAnApplicationThatNeverReachedAFinalStatus() {
        Application a = app(top, ApplicationStatus.APPLIED);
        assertThat(violations(List.of(a), List.of(), List.of())).contains("A -> Acme [APPLIED] never reached a final status");
    }

    @Test
    void detectsAnIneligibleStudentHoldingASeat() {
        Application a = app(weak, ApplicationStatus.SELECTED);
        assertThat(violations(List.of(a), List.of(a), List.of()))
                .contains("D -> Acme [SELECTED] but the student is not eligible");
    }

    @Test
    void detectsAnEligibleStudentRejectedWithoutBeingADuplicate() {
        Application a = app(top, ApplicationStatus.REJECTED);
        assertThat(violations(List.of(a), List.of(), List.of()))
                .contains("A -> Acme [REJECTED] was rejected although eligible and not a duplicate");
    }

    @Test
    void anEligibleRejectionIsFineWhenItIsTheDuplicateOfALiveApplication() {
        Application live = app(top, ApplicationStatus.SELECTED);
        Application duplicate = app(top, ApplicationStatus.REJECTED);
        assertThat(violations(List.of(live, duplicate), List.of(live), List.of())).isEmpty();
    }

    @Test
    void detectsTheSameStudentSelectedTwiceAtOneCompany() {
        Application a = app(top, ApplicationStatus.SELECTED);
        Application again = app(top, ApplicationStatus.SELECTED);
        assertThat(violations(List.of(a, again), List.of(a, again), List.of()))
                .contains("A selected 2 times at company 1", "A holds 2 live applications at company 1");
    }

    @Test
    void detectsDisagreementBetweenStatusesAndBoards() {
        Application a = app(top, ApplicationStatus.SELECTED);
        Application c = app(low, ApplicationStatus.WAITLISTED);
        assertThat(violations(List.of(a, c), List.of(c), List.of(a)))
                .contains("A -> Acme [SELECTED]: status and company board disagree about the seat",
                        "A -> Acme [SELECTED]: status and company board disagree about the waitlist");
    }

    @Test
    void generatedDataIsValidRepeatableAndVaried() {
        List<Student> first = PlacementDrive.generateStudents(300, 7);
        List<Student> again = PlacementDrive.generateStudents(300, 7);
        List<Student> other = PlacementDrive.generateStudents(300, 8);
        Set<String> rolls = new HashSet<>();
        Set<String> branches = new HashSet<>();
        Set<String> cgpas = new HashSet<>();
        boolean differs = false;
        for (int i = 0; i < first.size(); i++) {
            Student s = first.get(i);
            assertThat(s.problems()).isEmpty();
            assertThat(s.getName()).isEqualTo(again.get(i).getName());
            assertThat(s.getCgpa()).isEqualTo(again.get(i).getCgpa());
            if (!s.getName().equals(other.get(i).getName()) || s.getCgpa().compareTo(other.get(i).getCgpa()) != 0) {
                differs = true;
            }
            rolls.add(s.getRollNo());
            branches.add(s.getBranch());
            cgpas.add(s.getCgpa().toPlainString());
        }
        assertThat(differs).as("another seed gives other students").isTrue();
        assertThat(rolls).hasSize(300);
        assertThat(branches.size()).isGreaterThan(2);
        assertThat(cgpas.size()).isLessThan(150); // plenty of ties
        assertThat(first.get(0).getRollNo()).isEqualTo("GEN0001");

        List<Company> companies = PlacementDrive.generateCompanies(10, 6, 7);
        Set<String> names = new HashSet<>();
        boolean someTakeAll = false;
        boolean someLimit = false;
        for (int i = 0; i < companies.size(); i++) {
            Company c = companies.get(i);
            assertThat(c.problems()).isEmpty();
            assertThat(c.getId()).isEqualTo(i + 1);
            assertThat(c.getName()).isEqualTo(PlacementDrive.generateCompanies(10, 6, 7).get(i).getName());
            names.add(c.getName());
            if (c.getAllowedBranches().isEmpty()) {
                someTakeAll = true;
            } else {
                someLimit = true;
            }
        }
        assertThat(names).hasSize(10);
        assertThat(companies.get(9).getName()).isEqualTo("Company 10");
        assertThat(someTakeAll && someLimit).isTrue();
    }
}

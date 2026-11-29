package com.placewise;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

import static com.placewise.TestData.company;
import static com.placewise.TestData.student;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Student, Company and Application, including validation. */
class ModelTest {

    private static Student s(String roll, String name, String branch, int sem, String cgpa, int backlogs, String email) {
        return new Student(roll, name, branch, sem, new BigDecimal(cgpa), backlogs, email);
    }

    private static Student ok() {
        return s("R1", "Asha", "CSE", 4, "8.00", 0, null);
    }

    // ------------------------------------------------------------------ CGPA and text normalization

    @ParameterizedTest
    @CsvSource({"0,0.00", "10,10.00", "7.5,7.50", "7.555,7.56", "7.554,7.55", "9.999,10.00"})
    void cgpaAlwaysHasTwoDecimalsRoundedHalfUp(String raw, String expected) {
        assertThat(Student.twoDecimals(new BigDecimal(raw))).isEqualTo(new BigDecimal(expected));
        assertThat(s("R1", "A", "CSE", 1, raw, 0, null).getCgpa()).isEqualTo(new BigDecimal(expected));
    }

    @Test
    void studentConstructorCleansText() {
        Student s = new Student("  cs101 ", "  Asha Rao ", " cse ", 5, new BigDecimal("8.5"), 0, "  ");
        assertThat(s.getRollNo()).isEqualTo("CS101");
        assertThat(s.getName()).isEqualTo("Asha Rao");
        assertThat(s.getBranch()).isEqualTo("CSE");
        assertThat(s.getCgpa()).isEqualTo(new BigDecimal("8.50"));
        assertThat(s.getEmail()).isNull();
        assertThat(s.getEmailOrBlank()).isEmpty();
    }

    @Test
    void nullTextBecomesEmptyAndEmailIsKept() {
        Student empty = new Student(null, null, null, 1, BigDecimal.ONE, 0, null);
        assertThat(empty.getRollNo()).isEmpty();
        assertThat(empty.getName()).isEmpty();
        assertThat(empty.getBranch()).isEmpty();
        assertThat(new Student("A1", "A", "CSE", 1, BigDecimal.ONE, 0, " a@b.com ").getEmail()).isEqualTo("a@b.com");
        assertThat(Student.normalizeRoll(" cu2501 ")).isEqualTo("CU2501");
    }

    @Test
    void naturalOrderIsTheRankingOrder() {
        Student high = student("Z9", "Zed", "CSE", "9.00", 2);
        Student fewerBacklogs = student("Y1", "Yan", "CSE", "8.00", 0);
        Student moreBacklogs = student("A1", "Amy", "CSE", "8.00", 1);
        Student nameB = student("B2", "Bob", "CSE", "7.00", 0);
        Student nameA = student("C3", "alice", "CSE", "7.00", 0);
        Student sameNameLaterRoll = student("D4", "Alice", "CSE", "7.00", 0);
        List<Student> list = new ArrayList<>(List.of(nameB, sameNameLaterRoll, moreBacklogs, nameA, high, fewerBacklogs));
        Collections.sort(list);
        assertThat(list).containsExactly(high, fewerBacklogs, moreBacklogs, nameA, sameNameLaterRoll, nameB);
    }

    // ------------------------------------------------------------------ student validation

    @ParameterizedTest
    @CsvSource({"0.00,true", "0,true", "5.55,true", "10.00,true", "10.004,true", "10.005,false",
            "10.01,false", "-0.01,false", "-1,false", "11,false"})
    void cgpaBoundaries(String cgpa, boolean valid) {
        assertThat(s("R1", "Asha", "CSE", 4, cgpa, 0, null).problems().isEmpty()).isEqualTo(valid);
    }

    @ParameterizedTest
    @CsvSource({"0,false", "1,true", "4,true", "8,true", "9,false", "-3,false"})
    void semesterBoundaries(int semester, boolean valid) {
        assertThat(s("R1", "Asha", "CSE", semester, "8", 0, null).problems().isEmpty()).isEqualTo(valid);
    }

    @ParameterizedTest
    @CsvSource({"0,true", "1,true", "25,true", "-1,false", "-100,false"})
    void backlogBoundaries(int backlogs, boolean valid) {
        assertThat(s("R1", "Asha", "CSE", 4, "8", backlogs, null).problems().isEmpty()).isEqualTo(valid);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void blankRollNameAndBranchAreRejected(String blank) {
        assertThat(s(blank, "Asha", "CSE", 4, "8", 0, null).problems()).containsExactly("Roll number must not be blank");
        assertThat(s("R1", blank, "CSE", 4, "8", 0, null).problems()).containsExactly("Name must not be blank");
        assertThat(s("R1", "Asha", blank, 4, "8", 0, null).problems()).containsExactly("Branch must not be blank");
    }

    @ParameterizedTest
    @CsvSource({"a@b.com,true", "first.last@uni.edu.in,true", "no-at-sign,false", "a@b,false",
            "a b@c.com,false", "@c.com,false"})
    void emailFormat(String email, boolean valid) {
        assertThat(s("R1", "Asha", "CSE", 4, "8", 0, email).problems().isEmpty()).isEqualTo(valid);
    }

    @Test
    void everyProblemIsReportedInRuleOrder() {
        Student bad = s(" ", " ", " ", 9, "11", -1, "not-an-email");
        assertThat(bad.problems()).containsExactly(
                "Roll number must not be blank", "Name must not be blank", "Branch must not be blank",
                "Semester must be between 1 and 8", "CGPA must be between 0.00 and 10.00",
                "Active backlogs must not be negative", "Email address is not valid");
        assertThat(ok().problems()).isEmpty();
        ok().checkValid(); // no exception
    }

    @Test
    void checkValidThrowsWithTheWholeList() {
        Student bad = s("", "", "CSE", 9, "11", -1, "nope");
        assertThatThrownBy(bad::checkValid)
                .isInstanceOf(PlaceWiseException.class)
                .satisfies(e -> assertThat(((PlaceWiseException) e).getProblems()).hasSize(6))
                .hasMessageStartingWith("Invalid student: Roll number must not be blank")
                .hasMessageContaining("CGPA must be between 0.00 and 10.00");
    }

    @Test
    void isBetweenIsGenericAndIncludesBothEnds() {
        assertThat(Student.isBetween(2, 2, 4)).isTrue();
        assertThat(Student.isBetween(4, 2, 4)).isTrue();
        assertThat(Student.isBetween(1, 2, 4)).isFalse();
        assertThat(Student.isBetween(new BigDecimal("10.00"), BigDecimal.ZERO, BigDecimal.TEN)).isTrue();
        assertThat(Student.isBetween(new BigDecimal("10.01"), BigDecimal.ZERO, BigDecimal.TEN)).isFalse();
        assertThat(Student.isBetween("b", "a", "c")).isTrue();
    }

    // ------------------------------------------------------------------ company

    @Test
    void companyBranchesBecomeASortedReadOnlySet() {
        Company c = company("Acme", "7", 1, 3, " it ", "cse", "", "CSE");
        assertThat(c.getAllowedBranches()).containsExactly("CSE", "IT");
        assertThat(c.branchesLabel()).isEqualTo("CSE, IT");
        assertThatThrownBy(() -> c.getAllowedBranches().add("ECE")).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void emptyBranchSetAllowsEveryBranchIgnoringCase() {
        Company open = company("Open", "6", 0, 1);
        assertThat(open.allowsBranch("ANYTHING")).isTrue();
        assertThat(open.branchesLabel()).isEqualTo("ALL");
        Company cse = company("Acme", "6", 0, 1, "CSE");
        assertThat(cse.allowsBranch(" cse ")).isTrue();
        assertThat(cse.allowsBranch("ECE")).isFalse();
    }

    @Test
    void companyNullsAreCleanedAndWithIdOnlyChangesTheId() {
        Company c = new Company(0, null, new BigDecimal("7"), 0, null, null, 1);
        assertThat(c.getName()).isEmpty();
        assertThat(c.getAllowedBranches()).isEmpty();
        assertThat(c.getPackageLpa()).isEqualTo(new BigDecimal("0.00"));
        Company acme = company("Acme", "7", 1, 3, "CSE");
        Company saved = acme.withId(42);
        assertThat(saved.getId()).isEqualTo(42);
        assertThat(saved.getName()).isEqualTo("Acme");
        assertThat(saved.getAllowedBranches()).containsExactly("CSE");
        assertThat(acme.getId()).isZero();
    }

    @ParameterizedTest
    @CsvSource({"0.00,true", "10.00,true", "7.50,true", "10.01,false", "-0.01,false"})
    void companyMinCgpaBoundaries(String min, boolean valid) {
        Company c = new Company(0, "Acme", new BigDecimal(min), 0, Set.of(), BigDecimal.TEN, 1);
        assertThat(c.problems().isEmpty()).isEqualTo(valid);
    }

    @ParameterizedTest
    @CsvSource({"1,true", "100,true", "0,false", "-5,false"})
    void companySeatsMustBePositive(int seats, boolean valid) {
        Company c = new Company(0, "Acme", new BigDecimal("7"), 0, Set.of(), BigDecimal.TEN, seats);
        assertThat(c.problems().isEmpty()).isEqualTo(valid);
    }

    @Test
    void companyRulesAreAllReported() {
        assertThat(new Company(0, "  ", new BigDecimal("7"), 0, Set.of(), BigDecimal.TEN, 1).problems())
                .containsExactly("Company name must not be blank");
        assertThat(new Company(0, "A", new BigDecimal("7"), -1, Set.of(), BigDecimal.TEN, 1).problems())
                .containsExactly("Maximum backlogs must not be negative");
        assertThat(new Company(0, "A", new BigDecimal("7"), 0, Set.of(), new BigDecimal("-1"), 1).problems())
                .containsExactly("Package must not be negative");
        Company bad = new Company(0, "", new BigDecimal("12"), -1, Set.of(), new BigDecimal("-2"), 0);
        assertThatThrownBy(bad::checkValid)
                .isInstanceOf(PlaceWiseException.class)
                .hasMessageStartingWith("Invalid company: ")
                .satisfies(e -> assertThat(((PlaceWiseException) e).getProblems()).hasSize(5));
    }

    // ------------------------------------------------------------------ application

    @Test
    void applicationStartsAppliedAndTracksStatus() {
        Application a = new Application(student("R1", "8.00", 0), company(5, "Acme", "7", 0, 1));
        assertThat(a.getStatus()).isEqualTo(ApplicationStatus.APPLIED);
        a.setStatus(ApplicationStatus.SELECTED);
        assertThat(a.getStatus()).isEqualTo(ApplicationStatus.SELECTED);
        assertThat(a.key()).isEqualTo("R1@5");
        assertThat(a.toString()).isEqualTo("R1 -> Acme [SELECTED]");
    }

    @Test
    void sortFieldParsesNamesAndSortsWithRollNumberTieBreak() {
        assertThat(SortField.parse("cgpa")).isEqualTo(SortField.CGPA);
        assertThat(SortField.parse(" roll no ")).isEqualTo(SortField.ROLL_NO);
        assertThat(SortField.parse("bogus")).isNull();
        assertThat(SortField.parse(null)).isNull();
        List<Student> list = new ArrayList<>(List.of(student("B2", "Bea", "IT", "8.00", 1),
                student("A1", "amy", "CSE", "8.00", 0), student("C3", "Cal", "CSE", "9.00", 2)));
        SortField.CGPA.sort(list);
        assertThat(list).extracting(Student::getRollNo).containsExactly("C3", "A1", "B2");
        SortField.BRANCH.sort(list);
        assertThat(list).extracting(Student::getRollNo).containsExactly("A1", "C3", "B2");
        SortField.NAME.sort(list);
        assertThat(list).extracting(Student::getRollNo).containsExactly("A1", "B2", "C3");
        SortField.BACKLOGS.sort(list);
        assertThat(list).extracting(Student::getRollNo).containsExactly("A1", "B2", "C3");
        SortField.ROLL_NO.sort(list);
        assertThat(list).extracting(Student::getRollNo).containsExactly("A1", "B2", "C3");
    }
}

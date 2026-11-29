package com.placewise;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static com.placewise.TestData.company;
import static com.placewise.TestData.student;
import static org.assertj.core.api.Assertions.assertThat;

/** The three rules, the checker, the ranking order, and a check against a naive reference model. */
class EligibilityTest {

    private final EligibilityChecker checker = new EligibilityChecker();

    @ParameterizedTest
    @CsvSource({"7.50,7.50,true", "7.51,7.50,true", "7.49,7.50,false", "7.50,7.5,true", "0.00,0,true",
            "10.00,10,true", "9.99,10,false"})
    void cgpaRuleBoundary(String cgpa, String min, boolean pass) {
        String reason = new CgpaRule().check(student("R1", cgpa, 0), company("Acme", min, 5, 1));
        assertThat(reason == null).isEqualTo(pass);
    }

    @Test
    void cgpaRuleReasonMatchesTheSpecExample() {
        assertThat(new CgpaRule().check(student("R1", "6.80", 0), company("Acme", "7.50", 5, 1)))
                .isEqualTo("CGPA 6.80 is below required 7.50");
    }

    @ParameterizedTest
    @CsvSource({"0,0,true", "1,1,true", "2,1,false", "0,5,true", "5,5,true", "6,5,false"})
    void backlogRuleBoundary(int backlogs, int max, boolean pass) {
        String reason = new BacklogRule().check(student("R1", "8.00", backlogs), company("Acme", "6", max, 1));
        assertThat(reason == null).isEqualTo(pass);
    }

    @Test
    void branchRuleAllowsListedBranchesOnlyAndEmptyMeansAll() {
        Company c = company("Acme", "6", 0, 1, "CSE", "IT");
        assertThat(new BranchRule().check(student("R1", "Ann", "cse", "8", 0), c)).isNull();
        assertThat(new BranchRule().check(student("R2", "Bob", "ECE", "8", 0), c))
                .isEqualTo("Branch ECE is not allowed (allowed: CSE, IT)");
        Company open = company("Open", "6", 0, 1);
        assertThat(checker.isEligible(student("R1", "Ann", "MECH", "8", 0), open)).isTrue();
    }

    @Test
    void passesExactlyOnTheBoundariesAndFailsJustBelow() {
        Company c = company("Acme", "7.50", 2, 1, "CSE");
        assertThat(checker.isEligible(student("R1", "7.50", 2), c)).isTrue();
        assertThat(checker.isEligible(student("R1", "7.49", 2), c)).isFalse();
        assertThat(checker.isEligible(student("R2", "7.50", 3), c)).isFalse();
    }

    @Test
    void everyFailureIsReportedNotJustTheFirst() {
        Company c = company("Acme", "7.50", 1, 1, "CSE");
        EligibilityResult r = checker.check(student("R1", "Zed", "ECE", "6.80", 3), c);
        assertThat(r.eligible).isFalse();
        assertThat(r.failedReasons).containsExactly(
                "CGPA 6.80 is below required 7.50",
                "3 active backlog(s) exceed the allowed maximum of 1",
                "Branch ECE is not allowed (allowed: CSE)");
        assertThat(r.describe()).startsWith("NOT ELIGIBLE - CGPA 6.80 is below required 7.50; 3 active");
    }

    @Test
    void eligibleResultHasNoReasons() {
        EligibilityResult r = checker.check(student("R1", "8", 0), company("Acme", "7", 0, 1));
        assertThat(r.eligible).isTrue();
        assertThat(r.failedReasons).isEmpty();
        assertThat(r.describe()).isEqualTo("ELIGIBLE");
    }

    @Test
    void aRuleCanBeAPlainLambda() {
        EligibilityRule alwaysNo = (s, c) -> "closed";
        EligibilityChecker custom = new EligibilityChecker(List.of(new CgpaRule(), alwaysNo));
        EligibilityResult r = custom.check(student("R1", "9", 0), company("Acme", "7", 0, 1));
        assertThat(r.eligible).isFalse();
        assertThat(r.failedReasons).containsExactly("closed");
    }

    // ------------------------------------------------------------------ ranking order

    private static List<String> ranked(List<Student> students) {
        List<Student> copy = new ArrayList<>(students);
        Collections.sort(copy);
        List<String> rolls = new ArrayList<>();
        for (Student s : copy) {
            rolls.add(s.getRollNo());
        }
        return rolls;
    }

    @Test
    void rankingUsesCgpaThenBacklogsThenNameThenRoll() {
        assertThat(ranked(List.of(student("A", "7.00", 0), student("B", "9.00", 0), student("C", "8.00", 0))))
                .containsExactly("B", "C", "A");
        assertThat(ranked(List.of(student("A", "8.00", 2), student("B", "8.00", 0), student("C", "8.00", 1))))
                .containsExactly("B", "C", "A");
        assertThat(ranked(List.of(student("A", "zoya", "CSE", "8.00", 1), student("B", "Asha", "CSE", "8.00", 1),
                student("C", "bella", "CSE", "8.00", 1)))).containsExactly("B", "C", "A");
        assertThat(ranked(List.of(student("R3", "Same", "CSE", "8.00", 1), student("R1", "Same", "CSE", "8.00", 1),
                student("R2", "same", "CSE", "8.00", 1)))).containsExactly("R1", "R2", "R3");
    }

    @Test
    void rankingIsIdenticalForOneHundredShuffles() {
        List<Student> base = new ArrayList<>();
        Random random = new Random(7);
        for (int i = 0; i < 60; i++) {
            String cgpa = (6 + random.nextInt(3)) + ".00";
            base.add(student("R" + String.format("%03d", i), "N" + random.nextInt(4), "CSE", cgpa, random.nextInt(3)));
        }
        List<String> expected = ranked(base);
        for (int round = 0; round < 100; round++) {
            List<Student> shuffled = new ArrayList<>(base);
            Collections.shuffle(shuffled, new Random(round));
            assertThat(ranked(shuffled)).isEqualTo(expected);
        }
    }

    @Test
    void compareToIsAntisymmetric() {
        Student a = student("A", "N", "CSE", "8.00", 1);
        Student b = student("B", "n", "CSE", "8.00", 1);
        assertThat(a.compareTo(b)).isNegative();
        assertThat(b.compareTo(a)).isPositive();
        assertThat(a.compareTo(a)).isZero();
    }

    // ------------------------------------------------------------------ reference model

    private static final String[] BRANCHES = {"CSE", "IT", "ECE", "ME", "CE"};
    private static final String[] NAMES = {"Asha", "asha", "Bela", "Chirag", "Dev", "dev", "Esha", "Farah",
            "Gita", "Hari", "Ira", "Jay", "Kabir", "Lata", "Meera", "Neel", "Om", "Pia", "Quin", "Ravi"};

    private static int hundredths(BigDecimal value) {
        return value.movePointRight(2).intValueExact();
    }

    /** The rules written as simply as possible, with whole numbers instead of BigDecimal. */
    private static int naiveFailureCount(Student s, Company c) {
        int failures = 0;
        if (hundredths(s.getCgpa()) < hundredths(c.getMinCgpa())) {
            failures++;
        }
        if (s.getActiveBacklogs() > c.getMaxBacklogs()) {
            failures++;
        }
        if (!c.getAllowedBranches().isEmpty() && !c.getAllowedBranches().contains(s.getBranch())) {
            failures++;
        }
        return failures;
    }

    private static boolean naiveBetter(Student a, int ca, Student b, int cb) {
        if (ca != cb) {
            return ca > cb;
        }
        if (a.getActiveBacklogs() != b.getActiveBacklogs()) {
            return a.getActiveBacklogs() < b.getActiveBacklogs();
        }
        int byName = a.getName().toLowerCase().compareTo(b.getName().toLowerCase());
        if (byName != 0) {
            return byName < 0;
        }
        return a.getRollNo().compareTo(b.getRollNo()) < 0;
    }

    /** Position = how many students beat this one. */
    private static Student[] naiveGlobalOrder(List<Student> students) {
        int n = students.size();
        int[] cgpa = new int[n];
        for (int i = 0; i < n; i++) {
            cgpa[i] = hundredths(students.get(i).getCgpa());
        }
        Student[] ordered = new Student[n];
        for (int i = 0; i < n; i++) {
            int beatenBy = 0;
            for (int j = 0; j < n; j++) {
                if (j != i && naiveBetter(students.get(j), cgpa[j], students.get(i), cgpa[i])) {
                    beatenBy++;
                }
            }
            assertThat(ordered[beatenBy]).as("positions must be unique (strict total order)").isNull();
            ordered[beatenBy] = students.get(i);
        }
        return ordered;
    }

    @ParameterizedTest
    @ValueSource(longs = {1, 2, 3, 42, 2026})
    void productionAndNaiveImplementationsAgree(long seed) {
        Random random = new Random(seed);
        List<Student> students = new ArrayList<>();
        for (int i = 0; i < 5_000; i++) {
            BigDecimal cgpa = BigDecimal.valueOf(500 + 25 * random.nextInt(21), 2);
            students.add(new Student(String.format("R%05d", i), NAMES[random.nextInt(NAMES.length)],
                    BRANCHES[random.nextInt(BRANCHES.length)], 1 + random.nextInt(8), cgpa, random.nextInt(5), null));
        }
        List<Company> companies = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            Set<String> branches = new HashSet<>();
            int howMany = random.nextInt(4); // 0 means "all branches"
            for (int b = 0; b < howMany; b++) {
                branches.add(BRANCHES[random.nextInt(BRANCHES.length)]);
            }
            companies.add(new Company(i + 1, "Company" + i, BigDecimal.valueOf(550 + 25 * random.nextInt(15), 2),
                    random.nextInt(4), branches, BigDecimal.TEN, 5));
        }
        Student[] naiveOrder = naiveGlobalOrder(students);
        List<Student> shuffled = new ArrayList<>(students);
        Collections.shuffle(shuffled, new Random(seed + 1)); // production must not depend on input order
        for (Company company : companies) {
            List<String> expected = new ArrayList<>();
            for (Student s : naiveOrder) {
                if (naiveFailureCount(s, company) == 0) {
                    expected.add(s.getRollNo());
                }
            }
            List<Student> eligible = new ArrayList<>();
            for (Student s : shuffled) {
                if (checker.isEligible(s, company)) {
                    eligible.add(s);
                }
            }
            assertThat(ranked(eligible)).as("ranked eligible list of %s, seed %d", company.getName(), seed)
                    .isEqualTo(expected);
            for (Student s : students) {
                EligibilityResult result = checker.check(s, company);
                assertThat(result.failedReasons).hasSize(naiveFailureCount(s, company));
                assertThat(result.eligible).isEqualTo(naiveFailureCount(s, company) == 0);
            }
        }
    }
}

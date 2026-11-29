package com.placewise;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static com.placewise.TestData.company;
import static com.placewise.TestData.student;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Statistics, "why not eligible" and the what-if simulator. */
class InsightsTest {

    private final EligibilityChecker checker = new EligibilityChecker();

    @Test
    void branchSummaryCountsAverageAndHighestPerBranch() {
        List<Student> students = List.of(
                student("R1", "Ann", "CSE", "8.00", 0), student("R2", "Bob", "CSE", "9.00", 0),
                student("R3", "Cy", "CSE", "7.51", 0), student("R4", "Di", "IT", "6.00", 0));
        List<BranchSummary> summaries = Insights.branchSummaries(students);
        assertThat(summaries).extracting(s -> s.branch).containsExactly("CSE", "IT");
        BranchSummary cse = summaries.get(0);
        assertThat(cse.count).isEqualTo(3);
        assertThat(cse.averageCgpa).isEqualTo(new BigDecimal("8.17")); // 24.51 / 3 = 8.17
        assertThat(cse.highestCgpa).isEqualTo(new BigDecimal("9.00"));
        assertThat(summaries.get(1).averageCgpa).isEqualTo(new BigDecimal("6.00"));
    }

    @Test
    void emptyInputAndRounding() {
        assertThat(Insights.branchSummaries(List.of())).isEmpty();
        assertThat(Insights.averageCgpa(List.of())).isEqualTo(new BigDecimal("0.00"));
        assertThat(Insights.averageCgpa(List.of(student("A", "7.00", 0), student("B", "7.01", 0))))
                .isEqualTo(new BigDecimal("7.01")); // 7.005 rounds half up
    }

    @Test
    void placementSummaryIsHandComputed() {
        Company a = company(1, "A", "8.00", 0, 2);
        Company b = company(2, "B", "9.50", 0, 3, "IT");
        Student s1 = student("R1", "9.00", 0);             // eligible A only
        Student s2 = student("R2", "7.00", 0);             // eligible none
        Student s3 = student("R3", "Zo", "IT", "9.80", 0); // eligible A and B
        Student s4 = student("R4", "8.50", 0);             // eligible A only
        List<Application> apps = List.of(
                new Application(s1, a, ApplicationStatus.SELECTED),
                new Application(s3, a, ApplicationStatus.SELECTED),
                new Application(s3, b, ApplicationStatus.SELECTED),
                new Application(s4, a, ApplicationStatus.WAITLISTED),
                new Application(s2, a, ApplicationStatus.REJECTED),
                new Application(s2, b, ApplicationStatus.WITHDRAWN));
        PlacementSummary p = Insights.placementSummary(List.of(s1, s2, s3, s4), List.of(a, b), apps, checker);
        assertThat(p.totalStudents).isEqualTo(4);
        assertThat(p.totalCompanies).isEqualTo(2);
        assertThat(p.totalSeats).isEqualTo(5);
        assertThat(p.eligibleForAny).isEqualTo(3);
        assertThat(p.eligibleForNone).isEqualTo(1);
        assertThat(p.avgEligibleCompanies).isEqualTo(new BigDecimal("1.00")); // 4 pairs / 4 students
        assertThat(p.applications).isEqualTo(6);
        assertThat(p.selected).isEqualTo(3);
        assertThat(p.waitlisted).isEqualTo(1);
        assertThat(p.rejected).isEqualTo(1);
        assertThat(p.withdrawn).isEqualTo(1);
        assertThat(p.placedStudents).isEqualTo(2); // s3 holds two offers but counts once
        assertThat(p.placementPercent).isEqualTo(new BigDecimal("50.00"));
        Map<String, String> rows = p.toRows();
        assertThat(rows).containsEntry("Total students", "4").containsEntry("Placement percentage", "50.00%");
        assertThat(rows.keySet().iterator().next()).isEqualTo("Total students"); // insertion order kept
    }

    @Test
    void placementSummaryOfNothingIsAllZero() {
        PlacementSummary p = Insights.placementSummary(List.of(), List.of(), List.of(), checker);
        assertThat(p.totalStudents).isZero();
        assertThat(p.avgEligibleCompanies).isEqualTo(new BigDecimal("0.00"));
        assertThat(p.placementPercent).isEqualTo(new BigDecimal("0.00"));
    }

    // ------------------------------------------------------------------ why not eligible

    @Test
    void explanationMatchesTheSpecExample() {
        Explanation e = Insights.explain(checker, student("R1", "6.80", 2), company("Acme", "7.50", 1, 1));
        assertThat(e.eligible).isFalse();
        assertThat(e.cgpaShortfall).isEqualTo(new BigDecimal("0.70"));
        assertThat(e.backlogExcess).isEqualTo(1);
        assertThat(e.summary()).isEqualTo("Needs +0.70 CGPA and 1 fewer backlog");
        assertThat(e.needs()).containsExactly("+0.70 CGPA", "1 fewer backlog");
    }

    @Test
    void pluralBacklogsBranchGapAndSingleNeeds() {
        Explanation e = Insights.explain(checker, student("R1", "Ann", "ECE", "9.00", 4),
                company("Acme", "7", 1, 1, "CSE", "IT"));
        assertThat(e.summary()).isEqualTo("Needs 3 fewer backlogs; Branch ECE is not allowed (allowed: CSE, IT)");
        assertThat(e.branchBlocked).isTrue();
        assertThat(Insights.explain(checker, student("R1", "6.00", 0), company("A", "7", 0, 1)).summary())
                .isEqualTo("Needs +1.00 CGPA");
        assertThat(Insights.explain(checker, student("R1", "9.00", 2), company("A", "7", 0, 1)).summary())
                .isEqualTo("Needs 2 fewer backlogs");
    }

    @Test
    void exactBoundaryHasNoGapAndIsEligible() {
        Explanation e = Insights.explain(checker, student("R1", "7.50", 1), company("A", "7.50", 1, 1));
        assertThat(e.eligible).isTrue();
        assertThat(e.cgpaShortfall).isEqualTo(new BigDecimal("0.00"));
        assertThat(e.backlogExcess).isZero();
        assertThat(e.summary()).isEqualTo("Eligible: meets every criterion");
    }

    @Test
    void customRuleFailureWithoutNumericGapStillExplains() {
        EligibilityChecker strict = new EligibilityChecker(List.of((s, c) -> "closed"));
        Explanation e = Insights.explain(strict, student("R1", "9", 0), company("A", "7", 0, 1));
        assertThat(e.summary()).isEqualTo("Not eligible under the configured rules");
    }

    @Test
    void explanationAgreesWithCheckerOnRandomPairs() {
        Random random = new Random(11);
        for (int i = 0; i < 2_000; i++) {
            String branch = "IT";
            if (i % 2 == 0) {
                branch = "CSE";
            }
            Student s = new Student("R" + i, "N", branch, 4, BigDecimal.valueOf(random.nextInt(1001), 2),
                    random.nextInt(4), null);
            String[] allowed = new String[0];
            if (i % 3 == 0) {
                allowed = new String[] {"CSE"};
            }
            Company c = company("C", String.valueOf(5 + random.nextInt(5)), random.nextInt(3), 1, allowed);
            Explanation e = Insights.explain(checker, s, c);
            boolean noGap = e.cgpaShortfall.signum() == 0 && e.backlogExcess == 0 && !e.branchBlocked;
            assertThat(e.eligible).isEqualTo(noGap).isEqualTo(checker.isEligible(s, c));
        }
    }

    @Test
    void explainRejectionsListsOnlyTheCompaniesThatSaidNo() {
        List<Company> companies = List.of(company("Low", "7", 0, 1), company("High", "9", 0, 1),
                company("Mid", "8", 0, 1));
        assertThat(Insights.explainRejections(checker, student("R1", "7.60", 0), companies))
                .extracting(x -> x.company.getName()).containsExactly("High", "Mid");
    }

    // ------------------------------------------------------------------ what if

    private final List<Company> companies = List.of(
            company(1, "A", "7.50", 0, 1),        // needs 7.50 and no backlogs
            company(2, "B", "8.00", 1, 1),        // needs 8.00, one backlog allowed
            company(3, "C", "9.00", 0, 1),        // far away
            company(4, "D", "6.00", 2, 1, "IT")); // wrong branch for the CSE student

    @Test
    void whatIfUnlocksAreHandComputed() {
        Student ann = student("R1", "Ann", "CSE", "7.00", 2);
        WhatIfResult r = Insights.whatIf(checker, ann, companies, new BigDecimal("0.60"), 2);
        assertThat(r.scenario.getCgpa()).isEqualTo(new BigDecimal("7.60"));
        assertThat(r.scenario.getActiveBacklogs()).isZero();
        assertThat(r.alreadyEligible).isEmpty();
        assertThat(r.newlyUnlocked).extracting(Company::getName).containsExactly("A");
        assertThat(r.stillBlocked).extracting(Company::getName).containsExactly("B", "C", "D");
    }

    @Test
    void clearingBacklogsUnlocksBacklogGatedCompanies() {
        Student ann = student("R1", "Ann", "CSE", "8.20", 3);
        assertThat(Insights.whatIf(checker, ann, companies, BigDecimal.ZERO, 1).newlyUnlocked).isEmpty();
        assertThat(Insights.whatIf(checker, ann, companies, BigDecimal.ZERO, 2).newlyUnlocked)
                .extracting(Company::getName).containsExactly("B");
    }

    @Test
    void alreadyEligibleCompaniesAreNotCountedAsUnlocked() {
        WhatIfResult r = Insights.whatIf(checker, student("R1", "Ann", "CSE", "8.50", 0), companies,
                new BigDecimal("0.60"), 0);
        assertThat(r.alreadyEligible).extracting(Company::getName).containsExactly("A", "B");
        assertThat(r.newlyUnlocked).extracting(Company::getName).containsExactly("C"); // 9.10 >= 9.00
    }

    @Test
    void improvedCopyCapsCgpaAtTenAndBacklogsAtZeroAndLeavesTheOriginalAlone() {
        Student s = student("R1", "9.80", 1);
        Student scenario = Insights.improved(s, new BigDecimal("5"), 9);
        assertThat(scenario.getCgpa()).isEqualTo(new BigDecimal("10.00"));
        assertThat(scenario.getActiveBacklogs()).isZero();
        assertThat(s.getCgpa()).isEqualTo(new BigDecimal("9.80"));
        assertThat(s.getActiveBacklogs()).isEqualTo(1);
        assertThatThrownBy(() -> Insights.improved(s, new BigDecimal("-0.1"), 0))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Improvements must not be negative");
        assertThatThrownBy(() -> Insights.improved(s, BigDecimal.ZERO, -1)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void cohortUnlocksCountsNewlyEligibleStudentsPerCompany() {
        List<Student> students = List.of(
                student("R1", "Ann", "CSE", "7.00", 0),  // +0.5 -> 7.50: unlocks A
                student("R2", "Bob", "CSE", "7.00", 0),  // same
                student("R3", "Cy", "CSE", "7.60", 0),   // already eligible for A; 8.10 unlocks B
                student("R4", "Di", "IT", "5.60", 3));   // 3 backlogs: D needs <= 2, blocked
        Map<String, Long> unlocks = Insights.cohortUnlocks(checker, students, companies, new BigDecimal("0.50"), 0);
        assertThat(unlocks).containsEntry("A", 2L).containsEntry("B", 1L).containsEntry("C", 0L).containsEntry("D", 0L);
        assertThat(unlocks.keySet()).containsExactly("A", "B", "C", "D"); // alphabetical
    }
}

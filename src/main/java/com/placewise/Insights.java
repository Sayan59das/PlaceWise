package com.placewise;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * The questions PlaceWise answers about the data: why a student is not eligible, what would change
 * if a student improved, and the statistics used by the reports.
 */
public class Insights {

    private static final BigDecimal ZERO = new BigDecimal("0.00");

    // ------------------------------------------------------------------ why not eligible?

    /** Measures the gap on every criterion. The verdict itself always comes from the checker. */
    public static Explanation explain(EligibilityChecker checker, Student student, Company company) {
        BigDecimal shortfall = company.getMinCgpa().subtract(student.getCgpa()).max(ZERO); // 8.00 - 7.85 = 0.15
        int excess = Math.max(0, student.getActiveBacklogs() - company.getMaxBacklogs());     // 1 - 0 = 1
        boolean branchBlocked = !company.allowsBranch(student.getBranch());
        return new Explanation(student, company, checker.isEligible(student, company), shortfall, excess,
                branchBlocked);
    }

    /** The explanations for every company that rejects the student (a stream with map and filter). */
    public static List<Explanation> explainRejections(EligibilityChecker checker, Student student,
                                                      List<Company> companies) {
        return companies.stream()
                .map(company -> explain(checker, student, company))
                .filter(explanation -> !explanation.eligible)
                .toList();
    }

    // ------------------------------------------------------------------ what if?

    /** A copy of the student with a higher CGPA (at most 10.00) and fewer backlogs (at least 0). */
    public static Student improved(Student student, BigDecimal cgpaIncrease, int backlogsCleared) {
        if (cgpaIncrease.signum() < 0 || backlogsCleared < 0) {
            throw new IllegalArgumentException("Improvements must not be negative");
        }
        BigDecimal newCgpa = student.getCgpa().add(cgpaIncrease).min(Student.MAX_CGPA);
        int newBacklogs = Math.max(0, student.getActiveBacklogs() - backlogsCleared);
        return new Student(student.getRollNo(), student.getName(), student.getBranch(), student.getSemester(),
                newCgpa, newBacklogs, student.getEmail());
    }

    /** Checks the real student and the improved copy. The stored student is never changed. */
    public static WhatIfResult whatIf(EligibilityChecker checker, Student student, List<Company> companies,
                                      BigDecimal cgpaIncrease, int backlogsCleared) {
        WhatIfResult result = new WhatIfResult(student, improved(student, cgpaIncrease, backlogsCleared));
        for (Company company : companies) {
            boolean eligibleNow = checker.isEligible(student, company);
            boolean eligibleAfter = checker.isEligible(result.scenario, company);
            if (eligibleNow) {
                result.alreadyEligible.add(company);
            }
            if (!eligibleNow && eligibleAfter) {
                result.newlyUnlocked.add(company);
            }
            if (!eligibleAfter) {
                result.stillBlocked.add(company);
            }
        }
        return result;
    }

    /** For each company (by name, sorted): how many students the same improvement would unlock. */
    public static Map<String, Long> cohortUnlocks(EligibilityChecker checker, List<Student> students,
                                                  List<Company> companies, BigDecimal cgpaIncrease,
                                                  int backlogsCleared) {
        Map<String, Long> counts = new TreeMap<>();
        for (Company company : companies) {
            counts.put(company.getName(), 0L);
        }
        for (Student student : students) {
            WhatIfResult result = whatIf(checker, student, companies, cgpaIncrease, backlogsCleared);
            for (Company company : result.newlyUnlocked) {
                counts.put(company.getName(), counts.get(company.getName()) + 1);
            }
        }
        return counts;
    }

    // ------------------------------------------------------------------ statistics

    /** Count, average and highest CGPA of every branch, in branch order (a TreeMap is sorted by key). */
    public static List<BranchSummary> branchSummaries(List<Student> students) {
        Map<String, List<Student>> byBranch = new TreeMap<>();
        for (Student student : students) {
            List<Student> group = byBranch.get(student.getBranch());
            if (group == null) {
                group = new ArrayList<>();
                byBranch.put(student.getBranch(), group);
            }
            group.add(student);
        }
        List<BranchSummary> summaries = new ArrayList<>();
        for (Map.Entry<String, List<Student>> entry : byBranch.entrySet()) {
            List<Student> group = entry.getValue();
            BigDecimal highest = ZERO;
            for (Student student : group) {
                if (student.getCgpa().compareTo(highest) > 0) {
                    highest = student.getCgpa();
                }
            }
            summaries.add(new BranchSummary(entry.getKey(), group.size(), averageCgpa(group), highest));
        }
        return summaries;
    }

    public static BigDecimal averageCgpa(List<Student> students) {
        if (students.isEmpty()) {
            return ZERO;
        }
        BigDecimal sum = BigDecimal.ZERO;
        for (Student student : students) {
            sum = sum.add(student.getCgpa());
        }
        return sum.divide(BigDecimal.valueOf(students.size()), 2, RoundingMode.HALF_UP);
    }

    public static PlacementSummary placementSummary(List<Student> students, List<Company> companies,
                                                    List<Application> applications, EligibilityChecker checker) {
        PlacementSummary summary = new PlacementSummary();
        long eligiblePairs = 0; // how many (student, company) pairs are eligible
        for (Student student : students) {
            int count = 0;
            for (Company company : companies) {
                if (checker.isEligible(student, company)) {
                    count++;
                }
            }
            eligiblePairs += count;
            if (count > 0) {
                summary.eligibleForAny++;
            }
        }
        for (Company company : companies) {
            summary.totalSeats += company.getSeats();
        }
        Set<String> placed = new HashSet<>(); // a Set ignores repeats: two offers = one placed student
        for (Application application : applications) {
            ApplicationStatus status = application.getStatus();
            if (status == ApplicationStatus.SELECTED) {
                summary.selected++;
                placed.add(application.getStudent().getRollNo());
            } else if (status == ApplicationStatus.WAITLISTED) {
                summary.waitlisted++;
            } else if (status == ApplicationStatus.REJECTED) {
                summary.rejected++;
            } else if (status == ApplicationStatus.WITHDRAWN) {
                summary.withdrawn++;
            }
        }
        summary.totalStudents = students.size();
        summary.totalCompanies = companies.size();
        summary.eligibleForNone = students.size() - summary.eligibleForAny;
        summary.applications = applications.size();
        summary.placedStudents = placed.size();
        if (students.isEmpty()) {
            summary.avgEligibleCompanies = ZERO;
            summary.placementPercent = ZERO;
        } else {
            BigDecimal count = BigDecimal.valueOf(students.size());
            summary.avgEligibleCompanies = BigDecimal.valueOf(eligiblePairs).divide(count, 2, RoundingMode.HALF_UP);
            summary.placementPercent = BigDecimal.valueOf(placed.size()).multiply(BigDecimal.valueOf(100))
                    .divide(count, 2, RoundingMode.HALF_UP);
        }
        return summary;
    }
}

package com.placewise;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

/**
 * A company and its criteria. Like Student it never changes after it is made.
 * An EMPTY set of allowed branches means every branch may apply.
 * An id of 0 means "not saved yet": the storage gives the real id.
 */
public class Company {

    private final long id;
    private final String name;
    private final BigDecimal minCgpa;
    private final int maxBacklogs;
    private final Set<String> allowedBranches;
    private final BigDecimal packageLpa;
    private final int seats;

    public Company(long id, String name, BigDecimal minCgpa, int maxBacklogs, Set<String> allowedBranches,
                   BigDecimal packageLpa, int seats) {
        this.id = id;
        if (name == null) {
            this.name = "";
        } else {
            this.name = name.trim();
        }
        this.minCgpa = Student.twoDecimals(minCgpa);
        this.maxBacklogs = maxBacklogs;
        this.allowedBranches = cleanBranches(allowedBranches);
        if (packageLpa == null) {
            this.packageLpa = new BigDecimal("0.00");
        } else {
            this.packageLpa = packageLpa.setScale(2, RoundingMode.HALF_UP);
        }
        this.seats = seats;
    }

    /** Upper-case, no blanks, sorted (a TreeSet keeps its items in order). */
    private static Set<String> cleanBranches(Set<String> branches) {
        TreeSet<String> sorted = new TreeSet<>();
        if (branches != null) {
            for (String branch : branches) {
                if (branch != null && !branch.isBlank()) {
                    sorted.add(branch.trim().toUpperCase(Locale.ROOT));
                }
            }
        }
        return Collections.unmodifiableSet(sorted);
    }

    public long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public BigDecimal getMinCgpa() {
        return minCgpa;
    }

    public int getMaxBacklogs() {
        return maxBacklogs;
    }

    public Set<String> getAllowedBranches() {
        return allowedBranches;
    }

    public BigDecimal getPackageLpa() {
        return packageLpa;
    }

    public int getSeats() {
        return seats;
    }

    public boolean allowsBranch(String branch) {
        return allowedBranches.isEmpty() || allowedBranches.contains(branch.trim().toUpperCase(Locale.ROOT));
    }

    /** "CSE, IT", or "ALL" when every branch may apply. */
    public String branchesLabel() {
        if (allowedBranches.isEmpty()) {
            return "ALL";
        }
        return String.join(", ", allowedBranches);
    }

    /** The same company with another id (the storage uses this when it saves a new company). */
    public Company withId(long newId) {
        return new Company(newId, name, minCgpa, maxBacklogs, allowedBranches, packageLpa, seats);
    }

    /** Every rule this company breaks. An empty list means the company is valid. */
    public List<String> problems() {
        List<String> problems = new ArrayList<>();
        if (name.isBlank()) {
            problems.add("Company name must not be blank");
        }
        if (minCgpa.compareTo(Student.MIN_CGPA) < 0 || minCgpa.compareTo(Student.MAX_CGPA) > 0) {
            problems.add("Minimum CGPA must be between 0.00 and 10.00");
        }
        if (maxBacklogs < 0) {
            problems.add("Maximum backlogs must not be negative");
        }
        if (seats <= 0) {
            problems.add("Seats must be greater than zero");
        }
        if (packageLpa.signum() < 0) {
            problems.add("Package must not be negative");
        }
        return problems;
    }

    /** Throws a PlaceWiseException listing every problem, if there is any. */
    public void checkValid() {
        List<String> problems = problems();
        if (!problems.isEmpty()) {
            throw invalid(problems);
        }
    }

    /** The error for an invalid company, for example "Invalid company: Seats must be greater than zero". */
    public static PlaceWiseException invalid(List<String> problems) {
        return new PlaceWiseException("Invalid company: " + String.join("; ", problems), problems);
    }
}

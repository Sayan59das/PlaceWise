package com.placewise;

import java.math.BigDecimal;

/** Statistics of one branch. A simple holder of values. */
public class BranchSummary {

    public final String branch;
    public final long count;
    public final BigDecimal averageCgpa;
    public final BigDecimal highestCgpa;

    public BranchSummary(String branch, long count, BigDecimal averageCgpa, BigDecimal highestCgpa) {
        this.branch = branch;
        this.count = count;
        this.averageCgpa = averageCgpa;
        this.highestCgpa = highestCgpa;
    }
}

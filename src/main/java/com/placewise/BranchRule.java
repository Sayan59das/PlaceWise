package com.placewise;

/** Passes when the company takes every branch, or takes the student's branch. */
public class BranchRule implements EligibilityRule {

    @Override
    public String check(Student student, Company company) {
        if (company.allowsBranch(student.getBranch())) {
            return null;
        }
        return "Branch " + student.getBranch() + " is not allowed (allowed: " + company.branchesLabel() + ")";
    }
}

package com.placewise;

/** Passes when the student has no more active backlogs than the company allows. */
public class BacklogRule implements EligibilityRule {

    @Override
    public String check(Student student, Company company) {
        int backlogs = student.getActiveBacklogs();
        if (backlogs <= company.getMaxBacklogs()) {
            return null;
        }
        return backlogs + " active backlog(s) exceed the allowed maximum of " + company.getMaxBacklogs();
    }
}

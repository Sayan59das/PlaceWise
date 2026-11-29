package com.placewise;

import java.util.ArrayList;
import java.util.List;

/** The verdict for one student and one company. A simple holder of values. */
public class EligibilityResult {

    public final Student student;
    public final Company company;
    public final boolean eligible;
    public final List<String> failedReasons;

    public EligibilityResult(Student student, Company company, List<String> failedReasons) {
        this.student = student;
        this.company = company;
        this.failedReasons = new ArrayList<>(failedReasons);
        this.eligible = failedReasons.isEmpty();
    }

    /** "ELIGIBLE", or "NOT ELIGIBLE - " followed by every reason. */
    public String describe() {
        if (eligible) {
            return "ELIGIBLE";
        }
        return "NOT ELIGIBLE - " + String.join("; ", failedReasons);
    }
}

package com.placewise;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/** How far one student is from one company's criteria. A simple holder of values. */
public class Explanation {

    public final Student student;
    public final Company company;
    public final boolean eligible;
    public final BigDecimal cgpaShortfall; // 0.00 when the CGPA is high enough
    public final int backlogExcess;        // 0 when the backlogs are within the limit
    public final boolean branchBlocked;

    public Explanation(Student student, Company company, boolean eligible, BigDecimal cgpaShortfall,
                       int backlogExcess, boolean branchBlocked) {
        this.student = student;
        this.company = company;
        this.eligible = eligible;
        this.cgpaShortfall = cgpaShortfall;
        this.backlogExcess = backlogExcess;
        this.branchBlocked = branchBlocked;
    }

    /** What the student could change, for example ["+0.15 CGPA", "1 fewer backlog"]. */
    public List<String> needs() {
        List<String> needs = new ArrayList<>();
        if (cgpaShortfall.signum() > 0) {
            needs.add("+" + cgpaShortfall.toPlainString() + " CGPA");
        }
        if (backlogExcess == 1) {
            needs.add("1 fewer backlog");
        } else if (backlogExcess > 1) {
            needs.add(backlogExcess + " fewer backlogs");
        }
        return needs;
    }

    /** The sentence shown on screen, for example "Needs +0.15 CGPA and 1 fewer backlog". */
    public String summary() {
        if (eligible) {
            return "Eligible: meets every criterion";
        }
        List<String> parts = new ArrayList<>();
        List<String> needs = needs();
        if (!needs.isEmpty()) {
            parts.add("Needs " + String.join(" and ", needs));
        }
        if (branchBlocked) {
            parts.add("Branch " + student.getBranch() + " is not allowed (allowed: " + company.branchesLabel() + ")");
        }
        if (parts.isEmpty()) {
            parts.add("Not eligible under the configured rules");
        }
        return String.join("; ", parts);
    }
}

package com.placewise;

import java.util.ArrayList;
import java.util.List;

/**
 * Runs every rule and keeps EVERY failure, not only the first, so the user sees all reasons at once.
 * The checker only knows the EligibilityRule interface (polymorphism): a new rule is one new class.
 * It never changes after it is made, so many threads can share one checker.
 */
public class EligibilityChecker {

    private final List<EligibilityRule> rules = new ArrayList<>();

    /** The three standard rules. */
    public EligibilityChecker() {
        rules.add(new CgpaRule());
        rules.add(new BacklogRule());
        rules.add(new BranchRule());
    }

    /** Any rules you like; a rule can even be one lambda, because EligibilityRule has a single method. */
    public EligibilityChecker(List<EligibilityRule> rules) {
        this.rules.addAll(rules);
    }

    public EligibilityResult check(Student student, Company company) {
        List<String> failedReasons = new ArrayList<>();
        for (EligibilityRule rule : rules) {
            String reason = rule.check(student, company);
            if (reason != null) {
                failedReasons.add(reason);
            }
        }
        return new EligibilityResult(student, company, failedReasons);
    }

    public boolean isEligible(Student student, Company company) {
        return check(student, company).eligible;
    }
}

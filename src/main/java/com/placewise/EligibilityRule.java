package com.placewise;

/**
 * One eligibility condition. check() returns null when the student passes,
 * or a sentence saying why the student fails.
 */
public interface EligibilityRule {

    String check(Student student, Company company);
}

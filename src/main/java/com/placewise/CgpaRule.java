package com.placewise;

/** Passes when the student's CGPA is at least the company's minimum (exactly equal passes). */
public class CgpaRule implements EligibilityRule {

    @Override
    public String check(Student student, Company company) {
        if (student.getCgpa().compareTo(company.getMinCgpa()) >= 0) {
            return null;
        }
        return "CGPA " + student.getCgpa() + " is below required " + company.getMinCgpa();
    }
}

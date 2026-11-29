package com.placewise;

/**
 * One student applying to one company. It is the only object that changes: its status moves
 * during a placement drive. The status is volatile so every thread sees the newest value.
 */
public class Application {

    private final Student student;
    private final Company company;
    private volatile ApplicationStatus status;

    public Application(Student student, Company company) {
        this(student, company, ApplicationStatus.APPLIED);
    }

    public Application(Student student, Company company, ApplicationStatus status) {
        this.student = student;
        this.company = company;
        this.status = status;
    }

    public Student getStudent() {
        return student;
    }

    public Company getCompany() {
        return company;
    }

    public ApplicationStatus getStatus() {
        return status;
    }

    public void setStatus(ApplicationStatus status) {
        this.status = status;
    }

    /** Roll number plus company id: what makes one application unique in the database. */
    public String key() {
        return student.getRollNo() + "@" + company.getId();
    }

    @Override
    public String toString() {
        return student.getRollNo() + " -> " + company.getName() + " [" + status + "]";
    }
}

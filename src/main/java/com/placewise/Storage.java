package com.placewise;

import java.util.List;

/**
 * Where students, companies and applications are kept. There are two versions:
 * MemoryStorage (maps in RAM, for --no-db and tests) and DatabaseStorage (MySQL through JDBC).
 * The rest of the program only uses this interface, so it never knows which one it has.
 */
public interface Storage {

    /** Shown at start-up, for example "database". */
    String description();

    /** Every student, ordered by roll number. */
    List<Student> allStudents();

    /** The student with this (normalized) roll number, or null when there is none. */
    Student findStudent(String rollNo);

    void addStudent(Student student);

    /** Saves all of them, or none of them if one fails. */
    void addStudents(List<Student> students);

    /** Returns false when no student has that roll number. */
    boolean updateStudent(Student student);

    boolean deleteStudent(String rollNo);

    /** Every company, ordered by id. */
    List<Company> allCompanies();

    /** The company with this id, or null when there is none. */
    Company findCompany(long id);

    /** Saves a new company and returns it with the id the storage gave it. */
    Company addCompany(Company company);

    /** Returns false when no company has that id. */
    boolean updateCompany(Company company);

    boolean deleteCompany(long id);

    List<Application> allApplications();

    /** Throws away the stored applications and stores these instead (after a placement drive). */
    void replaceApplications(List<Application> applications);

    void close();
}

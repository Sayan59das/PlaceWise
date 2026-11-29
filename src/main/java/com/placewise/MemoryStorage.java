package com.placewise;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeMap;

/**
 * Keeps everything in maps in memory. Nothing is saved when the program ends.
 * Every method is synchronized because these maps are not safe for several threads at once.
 */
public class MemoryStorage implements Storage {

    private final TreeMap<String, Student> students = new TreeMap<>();               // sorted by roll number
    private final LinkedHashMap<Long, Company> companies = new LinkedHashMap<>();     // in the order they were added
    private final LinkedHashMap<String, Application> applications = new LinkedHashMap<>();
    private long lastCompanyId = 0;

    @Override
    public String description() {
        return "in-memory (data is lost on exit)";
    }

    @Override
    public synchronized List<Student> allStudents() {
        return new ArrayList<>(students.values());
    }

    @Override
    public synchronized Student findStudent(String rollNo) {
        return students.get(rollNo);
    }

    @Override
    public synchronized void addStudent(Student student) {
        if (students.containsKey(student.getRollNo())) {
            throw new PlaceWiseException("Roll number already exists: " + student.getRollNo());
        }
        students.put(student.getRollNo(), student);
    }

    @Override
    public synchronized void addStudents(List<Student> newStudents) {
        Set<String> seen = new HashSet<>();
        for (Student student : newStudents) {      // check everything first ...
            String roll = student.getRollNo();
            if (!seen.add(roll) || students.containsKey(roll)) {
                throw new PlaceWiseException("Roll number already exists: " + roll);
            }
        }
        for (Student student : newStudents) {      // ... then save everything
            students.put(student.getRollNo(), student);
        }
    }

    @Override
    public synchronized boolean updateStudent(Student student) {
        if (!students.containsKey(student.getRollNo())) {
            return false;
        }
        students.put(student.getRollNo(), student);
        return true;
    }

    @Override
    public synchronized boolean deleteStudent(String rollNo) {
        return students.remove(rollNo) != null;
    }

    @Override
    public synchronized List<Company> allCompanies() {
        return new ArrayList<>(companies.values());
    }

    @Override
    public synchronized Company findCompany(long id) {
        return companies.get(id);
    }

    @Override
    public synchronized Company addCompany(Company company) {
        if (nameTakenByAnother(company.getName(), -1)) {
            throw Company.invalid(List.of("Company name already exists: " + company.getName()));
        }
        lastCompanyId++;
        Company saved = company.withId(lastCompanyId);
        companies.put(saved.getId(), saved);
        return saved;
    }

    @Override
    public synchronized boolean updateCompany(Company company) {
        if (!companies.containsKey(company.getId())) {
            return false;
        }
        if (nameTakenByAnother(company.getName(), company.getId())) {
            throw Company.invalid(List.of("Company name already exists: " + company.getName()));
        }
        companies.put(company.getId(), company);
        return true;
    }

    /** Company names are unique, ignoring capital letters. */
    private boolean nameTakenByAnother(String name, long ownId) {
        String wanted = name.trim().toLowerCase(Locale.ROOT);
        for (Company company : companies.values()) {
            if (company.getId() != ownId && company.getName().toLowerCase(Locale.ROOT).equals(wanted)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public synchronized boolean deleteCompany(long id) {
        return companies.remove(id) != null;
    }

    @Override
    public synchronized List<Application> allApplications() {
        return new ArrayList<>(applications.values());
    }

    @Override
    public synchronized void replaceApplications(List<Application> newApplications) {
        applications.clear();
        for (Application application : newApplications) {
            applications.put(application.key(), application);
        }
    }

    @Override
    public void close() {
        // nothing to close
    }
}

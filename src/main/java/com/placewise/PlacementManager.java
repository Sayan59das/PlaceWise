package com.placewise;

import java.io.PrintStream;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Everything PlaceWise can do, in one place. The terminal menu and the web server both call this
 * class, so a rule can never be different in the two. It checks data before saving it, writes the
 * audit log, and uses a Storage (memory or database) to keep the data.
 */
public class PlacementManager implements AutoCloseable {

    private final Storage storage;
    private final Path dataDir;
    private final AuditLog audit;
    private final EligibilityChecker checker = new EligibilityChecker();

    public PlacementManager(Storage storage, Path dataDir) {
        this.storage = storage;
        this.dataDir = dataDir;
        this.audit = new AuditLog(dataDir.resolve("audit.log"));
    }

    public String storageDescription() {
        return storage.description();
    }

    public Path getDataDir() {
        return dataDir;
    }

    public EligibilityChecker getChecker() {
        return checker;
    }

    // ------------------------------------------------------------------ students

    public Student addStudent(Student student) {
        student.checkValid();
        storage.addStudent(student);
        return student;
    }

    public Student updateStudent(Student student) {
        student.checkValid();
        if (!storage.updateStudent(student)) {
            throw noStudent(student.getRollNo());
        }
        return student;
    }

    public void deleteStudent(String rollNo) {
        String key = Student.normalizeRoll(rollNo);
        if (!storage.deleteStudent(key)) {
            throw noStudent(key);
        }
    }

    /** The student, or null when there is none. */
    public Student findStudent(String rollNo) {
        return storage.findStudent(Student.normalizeRoll(rollNo));
    }

    /** The student, or an error when there is none. */
    public Student getStudent(String rollNo) {
        Student student = findStudent(rollNo);
        if (student == null) {
            throw noStudent(Student.normalizeRoll(rollNo));
        }
        return student;
    }

    private static PlaceWiseException noStudent(String rollNo) {
        return new PlaceWiseException("No student with roll number " + rollNo);
    }

    /** Students whose name contains the text (ignoring capitals), sorted by name. Blank text finds everyone. */
    public List<Student> searchStudents(String fragment) {
        String needle = fragment.trim().toLowerCase(Locale.ROOT);
        List<Student> matches = new ArrayList<>();
        for (Student student : storage.allStudents()) {
            if (student.getName().toLowerCase(Locale.ROOT).contains(needle)) {
                matches.add(student);
            }
        }
        SortField.NAME.sort(matches);
        return matches;
    }

    public List<Student> listStudents(SortField sort) {
        List<Student> all = storage.allStudents();
        sort.sort(all);
        return all;
    }

    // ------------------------------------------------------------------ companies

    public Company addCompany(Company company) {
        company.checkValid();
        return storage.addCompany(company);
    }

    public Company updateCompany(Company company) {
        company.checkValid();
        if (!storage.updateCompany(company)) {
            throw noCompany(company.getId());
        }
        return company;
    }

    public void deleteCompany(long id) {
        if (!storage.deleteCompany(id)) {
            throw noCompany(id);
        }
    }

    public Company getCompany(long id) {
        Company company = storage.findCompany(id);
        if (company == null) {
            throw noCompany(id);
        }
        return company;
    }

    private static PlaceWiseException noCompany(long id) {
        return new PlaceWiseException("No company with id " + id);
    }

    public List<Company> listCompanies() {
        return storage.allCompanies();
    }

    // ------------------------------------------------------------------ eligibility (every verdict is audited)

    public EligibilityResult check(String rollNo, long companyId) {
        Student student = getStudent(rollNo);
        Company company = getCompany(companyId);
        EligibilityResult result = checker.check(student, company);
        record(result);
        return result;
    }

    public List<EligibilityResult> checkAgainstAllCompanies(String rollNo) {
        Student student = getStudent(rollNo);
        List<EligibilityResult> results = new ArrayList<>();
        for (Company company : listCompanies()) {
            results.add(checker.check(student, company));
        }
        for (EligibilityResult result : results) {
            record(result);
        }
        return results;
    }

    public List<EligibilityResult> checkAllStudents(long companyId) {
        Company company = getCompany(companyId);
        List<EligibilityResult> results = new ArrayList<>();
        for (Student student : listStudents(SortField.ROLL_NO)) {
            results.add(checker.check(student, company));
        }
        for (EligibilityResult result : results) {
            record(result);
        }
        return results;
    }

    private void record(EligibilityResult result) {
        String verdict = "NOT ELIGIBLE";
        if (result.eligible) {
            verdict = "ELIGIBLE";
        }
        audit.log(AuditLog.ELIGIBILITY_CHECK, result.student.getRollNo() + " vs " + result.company.getName()
                + " -> " + verdict);
    }

    // ------------------------------------------------------------------ eligible and ranked lists

    /**
     * The eligible students of a company, by roll number. branch and minCgpa are optional filters
     * (null or blank = no filter). This is written with a stream and two filters.
     */
    public List<Student> eligibleStudents(long companyId, String branch, BigDecimal minCgpa) {
        Company company = getCompany(companyId);
        String wantedBranch = null;
        if (branch != null && !branch.isBlank()) {
            wantedBranch = branch.trim().toUpperCase(Locale.ROOT);
        }
        String onlyBranch = wantedBranch; // a lambda can only use variables that never change
        return listStudents(SortField.ROLL_NO).stream()
                .filter(student -> checker.isEligible(student, company))
                .filter(student -> onlyBranch == null || student.getBranch().equals(onlyBranch))
                .filter(student -> minCgpa == null || student.getCgpa().compareTo(minCgpa) >= 0)
                .toList();
    }

    /** The eligible students, best first (Student's natural order is the ranking order). */
    public List<Student> ranked(long companyId, String branch, BigDecimal minCgpa) {
        List<Student> ranked = new ArrayList<>(eligibleStudents(companyId, branch, minCgpa));
        Collections.sort(ranked);
        return ranked;
    }

    public List<Student> top(long companyId, String branch, BigDecimal minCgpa, int n) {
        List<Student> ranked = ranked(companyId, branch, minCgpa);
        if (n < 0) {
            throw new IllegalArgumentException("n must not be negative: " + n);
        }
        return ranked.stream().limit(n).toList();
    }

    /** One page of the ranking; pages start at 1. The ranks stay global: page 2 of 10 starts at rank 11. */
    public List<Student> page(long companyId, String branch, BigDecimal minCgpa, int page, int pageSize) {
        List<Student> ranked = ranked(companyId, branch, minCgpa);
        if (page < 1 || pageSize < 1) {
            throw new IllegalArgumentException("page and pageSize must be at least 1");
        }
        long skipped = (long) (page - 1) * pageSize;
        return ranked.stream().skip(skipped).limit(pageSize).toList();
    }

    // ------------------------------------------------------------------ why not, what if

    public Explanation explain(Student student, Company company) {
        return Insights.explain(checker, student, company);
    }

    public List<Explanation> explainRejections(Student student, List<Company> companies) {
        return Insights.explainRejections(checker, student, companies);
    }

    public WhatIfResult whatIf(Student student, List<Company> companies, BigDecimal cgpaIncrease,
                               int backlogsCleared) {
        return Insights.whatIf(checker, student, companies, cgpaIncrease, backlogsCleared);
    }

    public Map<String, Long> cohortUnlocks(List<Company> companies, BigDecimal cgpaIncrease, int backlogsCleared) {
        return Insights.cohortUnlocks(checker, listStudents(SortField.ROLL_NO), companies, cgpaIncrease,
                backlogsCleared);
    }

    // ------------------------------------------------------------------ CSV import

    /** Imports students. The good rows are saved in ONE transaction: all of them or none. */
    public ImportSummary importStudents(Path file, Path rejectsFile) {
        List<CsvRow> rows = CsvFile.readStudents(file);
        Set<String> existing = new HashSet<>();
        for (Student student : storage.allStudents()) {
            existing.add(student.getRollNo());
        }
        List<Student> toStore = new ArrayList<>();
        for (CsvRow row : rows) {
            if (!row.isRejected()) {
                String roll = row.student.getRollNo();
                if (existing.contains(roll)) {
                    row.reason = "roll number " + roll + " already exists";
                } else {
                    toStore.add(row.student);
                }
            }
        }
        try {
            storage.addStudents(toStore);
        } catch (PlaceWiseException e) {
            throw new PlaceWiseException("Nothing was imported: " + e.getMessage(), e);
        }
        return finishImport(rows, toStore.size(), rejectsFile);
    }

    /** Imports companies one by one, so a clash with a stored name only rejects that row. */
    public ImportSummary importCompanies(Path file, Path rejectsFile) {
        List<CsvRow> rows = CsvFile.readCompanies(file);
        int stored = 0;
        for (CsvRow row : rows) {
            if (!row.isRejected()) {
                try {
                    storage.addCompany(row.company);
                    stored++;
                } catch (PlaceWiseException e) {
                    row.reason = e.getMessage();
                }
            }
        }
        return finishImport(rows, stored, rejectsFile);
    }

    /** Writes the refused rows to the rejects file (only when there are any). */
    private static ImportSummary finishImport(List<CsvRow> rows, int imported, Path rejectsFile) {
        List<CsvRow> rejected = new ArrayList<>();
        for (CsvRow row : rows) {
            if (row.isRejected()) {
                rejected.add(row);
            }
        }
        if (rejected.isEmpty()) {
            return new ImportSummary(rows.size(), imported, 0, null);
        }
        CsvFile.writeRejects(rejectsFile, rejected);
        return new ImportSummary(rows.size(), imported, rejected.size(), rejectsFile);
    }

    // ------------------------------------------------------------------ reports and export

    public Report eligibleReport(long companyId) {
        Company company = getCompany(companyId);
        return Report.eligibleList(company, eligibleStudents(companyId, null, null));
    }

    public Report rankedReport(long companyId) {
        Company company = getCompany(companyId);
        return Report.rankedList(company, ranked(companyId, null, null));
    }

    public Report branchReport() {
        return Report.branchSummary(Insights.branchSummaries(listStudents(SortField.ROLL_NO)));
    }

    public PlacementSummary overallSummary() {
        return Insights.placementSummary(listStudents(SortField.ROLL_NO), listCompanies(), storage.allApplications(),
                checker);
    }

    public Report overallReport() {
        return Report.overallSummary(overallSummary());
    }

    /** Every report, first as text files and then as CSV files. */
    public List<Path> exportAllReports(Path directory) {
        List<Path> written = new ArrayList<>();
        boolean[] formats = {false, true}; // false = text, true = CSV
        for (boolean csv : formats) {
            for (Company company : listCompanies()) {
                written.add(eligibleReport(company.getId()).write(directory, "eligible-" + company.getName(), csv));
                written.add(rankedReport(company.getId()).write(directory, "ranked-" + company.getName(), csv));
            }
            written.add(branchReport().write(directory, "branch-summary", csv));
            written.add(overallReport().write(directory, "overall-summary", csv));
        }
        return written;
    }

    public int exportStudents(Path file) {
        List<Student> all = listStudents(SortField.ROLL_NO);
        CsvFile.writeStudents(file, all);
        return all.size();
    }

    public int exportCompanies(Path file) {
        List<Company> all = listCompanies();
        CsvFile.writeCompanies(file, all);
        return all.size();
    }

    // ------------------------------------------------------------------ placement drive

    /** A drive on generated students and companies. Nothing is saved. */
    public PlacementDrive runGeneratedDrive(int students, int companies, int seats, int recruiters, long seed,
                                            PrintStream progress) {
        PlacementDrive.checkSettings(students, companies, seats, recruiters);
        PlacementDrive drive = new PlacementDrive(PlacementDrive.generateStudents(students, seed),
                PlacementDrive.generateCompanies(companies, seats, seed), recruiters, seed, checker, audit, progress);
        drive.run();
        return drive;
    }

    /** A drive on the stored data. The results replace the stored applications. */
    public PlacementDrive runStoredDrive(int recruiters, long seed, PrintStream progress) {
        PlacementDrive.checkSettings(1, 1, 1, recruiters);
        List<Student> students = listStudents(SortField.ROLL_NO);
        List<Company> companies = listCompanies();
        if (students.isEmpty() || companies.isEmpty()) {
            throw new PlaceWiseException("Add at least one student and one company first (or import the sample data)");
        }
        PlacementDrive drive = new PlacementDrive(students, companies, recruiters, seed, checker, audit, progress);
        drive.run();
        try {
            storage.replaceApplications(onePerPair(drive.getApplications()));
            drive.setSavedNote("Results saved (the stored applications were replaced)");
        } catch (PlaceWiseException e) {
            drive.setSavedNote("Results could NOT be saved: " + e.getMessage());
        }
        return drive;
    }

    /** One application per (student, company): the live one is kept, not the rejected duplicate. */
    private static List<Application> onePerPair(List<Application> all) {
        Map<String, Application> chosen = new LinkedHashMap<>();
        for (Application application : all) {
            Application old = chosen.get(application.key());
            if (old == null || old.getStatus() == ApplicationStatus.REJECTED) {
                chosen.put(application.key(), application);
            }
        }
        return new ArrayList<>(chosen.values());
    }

    // ------------------------------------------------------------------ audit log and shutting down

    /** Copies the audit log to audit-backup.log in the data folder. */
    public Path backupAudit() {
        Path backup = dataDir.resolve("audit-backup.log");
        AuditLog.copy(audit.getFile(), backup);
        return backup;
    }

    /** Closes the audit log, backs it up, and closes the storage, even if one of the steps fails. */
    @Override
    public void close() {
        PlaceWiseException firstFailure = null;
        try {
            audit.close();
        } catch (PlaceWiseException e) {
            firstFailure = e;
        }
        try {
            backupAudit();
        } catch (PlaceWiseException e) {
            if (firstFailure == null) {
                firstFailure = e;
            }
        }
        storage.close();
        if (firstFailure != null) {
            throw firstFailure;
        }
    }
}

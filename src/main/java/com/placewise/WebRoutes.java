package com.placewise;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Every action of the web page: one switch on "METHOD /path" and one small method per action.
 * Each method reads its values with Form, calls the SAME PlacementManager the terminal uses, and
 * returns maps and lists that Json turns into text. No rule lives here.
 */
public class WebRoutes {

    private static final int RACE_ATTEMPTS = 5;

    private final PlacementManager manager;

    public WebRoutes(PlacementManager manager) {
        this.manager = manager;
    }

    /** The answer for one request, or null when there is no such route. */
    public Object handle(String route, Form form) {
        switch (route) {
            case "GET /api/overview":
                return overview();
            case "GET /api/students":
                return students(form);
            case "POST /api/students/add":
                return addStudent(form);
            case "POST /api/students/update":
                return updateStudent(form);
            case "POST /api/students/delete":
                return deleteStudent(form);
            case "GET /api/companies":
                return companies();
            case "POST /api/companies/add":
                return addCompany(form);
            case "POST /api/companies/update":
                return updateCompany(form);
            case "POST /api/companies/delete":
                return deleteCompany(form);
            case "GET /api/eligibility/student":
                return eligibilityOfStudent(form);
            case "GET /api/eligibility/company":
                return eligibilityForCompany(form);
            case "GET /api/ranked":
                return ranked(form);
            case "GET /api/explain":
                return explain(form);
            case "GET /api/what-if":
                return whatIf(form);
            case "POST /api/drive/generated":
                return generatedDrive(form);
            case "POST /api/drive/stored":
                return storedDrive(form);
            case "POST /api/drive/race":
                return race(form);
            case "POST /api/drive/lifecycle":
                return lifecycle();
            case "GET /api/report":
                return report(form);
            case "POST /api/export":
                return export(form);
            case "POST /api/import/sample":
                return importSample(form);
            case "POST /api/import/upload":
                return importUpload(form);
            default:
                return null;
        }
    }

    // ------------------------------------------------------------------ overview, students, companies

    private Object overview() {
        PlacementSummary s = manager.overallSummary();
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("totalStudents", s.totalStudents);
        summary.put("totalCompanies", s.totalCompanies);
        summary.put("totalSeats", s.totalSeats);
        summary.put("eligibleForAny", s.eligibleForAny);
        summary.put("eligibleForNone", s.eligibleForNone);
        summary.put("avgEligibleCompanies", s.avgEligibleCompanies);
        summary.put("applications", s.applications);
        summary.put("selected", s.selected);
        summary.put("waitlisted", s.waitlisted);
        summary.put("placedStudents", s.placedStudents);
        summary.put("placementPercent", s.placementPercent);
        List<Map<String, Object>> branches = new ArrayList<>();
        for (BranchSummary b : Insights.branchSummaries(manager.listStudents(SortField.ROLL_NO))) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("branch", b.branch);
            row.put("count", b.count);
            row.put("averageCgpa", b.averageCgpa);
            row.put("highestCgpa", b.highestCgpa);
            branches.add(row);
        }
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("storage", manager.storageDescription());
        json.put("summary", summary);
        json.put("branches", branches);
        return json;
    }

    private Object students(Form form) {
        SortField sort = SortField.parse(form.text("sort"));
        if (sort == null) {
            sort = SortField.ROLL_NO;
        }
        List<Student> found = new ArrayList<>(manager.searchStudents(form.text("search"))); // blank = everyone
        sort.sort(found);
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("students", studentList(found));
        json.put("sort", sort.name());
        return json;
    }

    private Object addStudent(Form form) {
        Student saved = manager.addStudent(studentFrom(form));
        return message("Added " + saved.getRollNo() + " - " + saved.getName() + ".");
    }

    private Object updateStudent(Form form) {
        Student saved = manager.updateStudent(studentFrom(form));
        return message("Updated " + saved.getRollNo() + ".");
    }

    private Object deleteStudent(Form form) {
        Student student = manager.getStudent(form.text("rollNo"));
        manager.deleteStudent(student.getRollNo());
        return message("Deleted " + student.getRollNo() + " - " + student.getName() + ".");
    }

    private static Student studentFrom(Form form) {
        String rollNo = form.text("rollNo");
        String name = form.text("name");
        String branch = form.text("branch");
        int semester = form.integer("semester");
        BigDecimal cgpa = form.decimal("cgpa");
        int backlogs = form.integer("activeBacklogs");
        return new Student(rollNo, name, branch, semester, cgpa, backlogs, form.text("email"));
    }

    private Object companies() {
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("companies", companyList(manager.listCompanies()));
        return json;
    }

    private Object addCompany(Form form) {
        Company saved = manager.addCompany(companyFrom(form, 0));
        return message("Added company " + saved.getId() + " - " + saved.getName() + ".");
    }

    private Object updateCompany(Form form) {
        Company saved = manager.updateCompany(companyFrom(form, form.number("id")));
        return message("Updated company " + saved.getId() + " - " + saved.getName() + ".");
    }

    private Object deleteCompany(Form form) {
        Company company = manager.getCompany(form.number("id"));
        manager.deleteCompany(company.getId());
        return message("Deleted " + company.getName() + " (and its applications).");
    }

    private static Company companyFrom(Form form, long id) {
        String name = form.text("name");
        BigDecimal minCgpa = form.decimal("minCgpa");
        int maxBacklogs = form.integer("maxBacklogs");
        Set<String> branches = new HashSet<>(); // "all" (or nothing) = every branch
        if (!form.text("branches").equalsIgnoreCase("all")) {
            branches = MainMenu.parseBranches(form.text("branches"));
        }
        BigDecimal packageLpa = form.decimal("packageLpa");
        int seats = form.integer("seats");
        return new Company(id, name, minCgpa, maxBacklogs, branches, packageLpa, seats);
    }

    // ------------------------------------------------------------------ eligibility, lists, why not, what if

    private Object eligibilityOfStudent(Form form) {
        String rollNo = form.text("rollNo");
        Student student = manager.getStudent(rollNo);
        List<EligibilityResult> results = manager.checkAgainstAllCompanies(rollNo);
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("student", studentJson(student));
        json.put("rows", verdicts(results));
        return json;
    }

    private Object eligibilityForCompany(Form form) {
        long companyId = form.number("companyId");
        Company company = manager.getCompany(companyId);
        List<EligibilityResult> results = manager.checkAllStudents(companyId);
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("company", companyJson(company));
        json.put("rows", verdicts(results));
        return json;
    }

    /** One row per verdict, with which criteria fail and the sentence that explains it. */
    private List<Map<String, Object>> verdicts(List<EligibilityResult> results) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (EligibilityResult result : results) {
            Explanation explanation = manager.explain(result.student, result.company);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("student", studentJson(result.student));
            row.put("company", companyJson(result.company));
            row.put("eligible", result.eligible);
            row.put("cgpaFails", explanation.cgpaShortfall.signum() > 0);
            row.put("backlogsFail", explanation.backlogExcess > 0);
            row.put("branchFails", explanation.branchBlocked);
            row.put("remark", explanation.summary());
            rows.add(row);
        }
        return rows;
    }

    private Object ranked(Form form) {
        long companyId = form.number("companyId");
        String branch = form.text("branch");
        BigDecimal minCgpa = form.decimal("minCgpa", null);
        int page = form.integer("page", 1);
        int pageSize = form.integer("pageSize", 10);
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("company", companyJson(manager.getCompany(companyId)));
        json.put("total", manager.eligibleStudents(companyId, branch, minCgpa).size());
        json.put("page", page);
        json.put("pageSize", pageSize);
        List<Student> students = manager.page(companyId, branch, minCgpa, page, pageSize);
        List<Map<String, Object>> rows = new ArrayList<>();
        int rank = (page - 1) * pageSize + 1; // ranks stay global: page 2 of 10 starts at 11
        for (Student student : students) {
            Map<String, Object> row = studentJson(student);
            row.put("rank", rank);
            rows.add(row);
            rank++;
        }
        json.put("students", rows);
        return json;
    }

    private Object explain(Form form) {
        Student student = manager.getStudent(form.text("rollNo"));
        List<Company> companies = manager.listCompanies();
        List<Map<String, Object>> rejections = new ArrayList<>();
        for (Explanation explanation : manager.explainRejections(student, companies)) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("company", companyJson(explanation.company));
            row.put("cgpaShortfall", explanation.cgpaShortfall);
            row.put("backlogExcess", explanation.backlogExcess);
            row.put("branchBlocked", explanation.branchBlocked);
            row.put("needs", explanation.needs());
            row.put("summary", explanation.summary());
            rejections.add(row);
        }
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("student", studentJson(student));
        json.put("companies", companies.size());
        json.put("rejections", rejections);
        return json;
    }

    private Object whatIf(Form form) {
        Student student = manager.getStudent(form.text("rollNo"));
        BigDecimal increase = form.decimal("cgpaIncrease", BigDecimal.ZERO);
        int cleared = form.integer("backlogsCleared", 0);
        List<Company> companies = manager.listCompanies();
        WhatIfResult result = manager.whatIf(student, companies, increase, cleared);
        Map<String, Long> unlocks = manager.cohortUnlocks(companies, increase, cleared);
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("student", studentJson(student));
        json.put("scenario", studentJson(result.scenario));
        json.put("alreadyEligible", names(result.alreadyEligible));
        json.put("newlyUnlocked", names(result.newlyUnlocked));
        json.put("stillBlocked", names(result.stillBlocked));
        json.put("cohortUnlocks", unlocks);
        return json;
    }

    // ------------------------------------------------------------------ placement drive and demos

    private Object generatedDrive(Form form) {
        int students = form.integer("students", PlacementDrive.DEFAULT_STUDENTS);
        int companies = form.integer("companies", PlacementDrive.DEFAULT_COMPANIES);
        int seats = form.integer("seats", PlacementDrive.DEFAULT_SEATS);
        int recruiters = form.integer("recruiters", PlacementDrive.DEFAULT_RECRUITERS);
        long seed = form.number("seed", PlacementDrive.DEFAULT_SEED);
        ByteArrayOutputStream progress = new ByteArrayOutputStream(); // the progress lines are collected here
        PlacementDrive drive = manager.runGeneratedDrive(students, companies, seats, recruiters, seed,
                new PrintStream(progress, true, StandardCharsets.UTF_8));
        return driveJson(drive, progress);
    }

    private Object storedDrive(Form form) {
        int recruiters = form.integer("recruiters", PlacementDrive.DEFAULT_RECRUITERS);
        long seed = form.number("seed", PlacementDrive.DEFAULT_SEED);
        ByteArrayOutputStream progress = new ByteArrayOutputStream();
        PlacementDrive drive = manager.runStoredDrive(recruiters, seed,
                new PrintStream(progress, true, StandardCharsets.UTF_8));
        return driveJson(drive, progress);
    }

    private static Map<String, Object> driveJson(PlacementDrive drive, ByteArrayOutputStream progress) {
        List<Map<String, Object>> boards = new ArrayList<>();
        for (CompanyBoard board : drive.getBoards()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("company", board.getCompany().getName());
            row.put("seats", board.getCompany().getSeats());
            row.put("selected", applicants(board.getSelected()));
            row.put("waitlisted", applicants(board.getWaitlisted()));
            boards.add(row);
        }
        List<String> progressLines = new ArrayList<>();
        String printed = progress.toString(StandardCharsets.UTF_8);
        if (!printed.isEmpty()) {
            for (String line : printed.split("\\R")) { // \R = any line break
                progressLines.add(line);
            }
        }
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("boards", boards);
        json.put("applications", drive.getApplications().size());
        json.put("selected", drive.count(ApplicationStatus.SELECTED));
        json.put("waitlisted", drive.count(ApplicationStatus.WAITLISTED));
        json.put("rejected", drive.count(ApplicationStatus.REJECTED));
        json.put("withdrawn", drive.count(ApplicationStatus.WITHDRAWN));
        json.put("placedStudents", drive.placedStudents());
        json.put("recruiters", drive.getRecruiters());
        json.put("elapsedMs", drive.getElapsedMillis());
        json.put("violations", drive.checkInvariants());
        json.put("persistence", drive.getSavedNote());
        json.put("progress", progressLines);
        return json;
    }

    private static List<Map<String, Object>> applicants(List<Application> applications) {
        List<Map<String, Object>> json = new ArrayList<>();
        for (Application application : applications) {
            json.add(studentJson(application.getStudent()));
        }
        return json;
    }

    private Object race(Form form) {
        int threads = form.integer("threads", RaceDemo.DEFAULT_THREADS);
        int seats = form.integer("seats", RaceDemo.DEFAULT_SEATS);
        int window = form.integer("window", RaceDemo.DEFAULT_WINDOW_MILLIS);
        RaceDemo demo = new RaceDemo(threads, RaceDemo.DEFAULT_COMPANIES, seats, RaceDemo.DEFAULT_ATTEMPTS, window,
                RaceDemo.DEFAULT_SEED);
        int runs = 1;
        try {
            demo.run();
            while (demo.getUnsafeOversold() == 0 && runs < RACE_ATTEMPTS) {
                demo.run(); // this run was lucky: try again
                runs++;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new PlaceWiseException("The demo was interrupted", e);
        }
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("threads", demo.getThreads());
        json.put("attempts", demo.getAttempts());
        json.put("totalSeats", demo.getTotalSeats());
        json.put("unsafeGranted", demo.getUnsafeGranted());
        json.put("unsafeOversold", demo.getUnsafeOversold());
        json.put("safeGranted", demo.getSafeGranted());
        json.put("safeOversold", demo.getSafeOversold());
        json.put("runs", runs);
        json.put("lines", demo.lines());
        return json;
    }

    private Object lifecycle() {
        List<Map<String, Object>> states = new ArrayList<>();
        try {
            for (Thread.State state : new ThreadLifecycleDemo().run()) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("state", state.name());
                row.put("meaning", ThreadLifecycleDemo.explain(state));
                states.add(row);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new PlaceWiseException("The demo was interrupted", e);
        }
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("states", states);
        return json;
    }

    // ------------------------------------------------------------------ reports, export, import

    private Object report(Form form) {
        String name = form.text("name");
        Report report;
        if (name.equals("overall")) {
            report = manager.overallReport();
        } else if (name.equals("branch")) {
            report = manager.branchReport();
        } else if (name.equals("eligible")) {
            report = manager.eligibleReport(form.number("companyId"));
        } else if (name.equals("ranked")) {
            report = manager.rankedReport(form.number("companyId"));
        } else {
            throw new IllegalArgumentException("Unknown report: " + name);
        }
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("title", report.getTitle());
        json.put("headers", report.getHeaders());
        json.put("rows", report.getRows());
        return json;
    }

    /** Exports always use fixed names inside the data folder: the page can never choose a path. */
    private Object export(Form form) {
        String what = form.text("what");
        Path dataDir = manager.getDataDir();
        List<Path> files = new ArrayList<>();
        if (what.equals("reports")) {
            files.addAll(manager.exportAllReports(dataDir.resolve("reports")));
        } else if (what.equals("students")) {
            Path file = dataDir.resolve("students-export.csv");
            manager.exportStudents(file);
            files.add(file);
        } else if (what.equals("companies")) {
            Path file = dataDir.resolve("companies-export.csv");
            manager.exportCompanies(file);
            files.add(file);
        } else if (what.equals("audit")) {
            files.add(manager.backupAudit());
        } else {
            throw new IllegalArgumentException("Unknown export: " + what);
        }
        List<String> paths = new ArrayList<>();
        for (Path file : files) {
            paths.add(file.toString());
        }
        Map<String, Object> json = new LinkedHashMap<>();
        if (files.size() == 1) {
            json.put("message", "Wrote 1 file");
        } else {
            json.put("message", "Wrote " + files.size() + " files");
        }
        json.put("files", paths);
        return json;
    }

    private Object importSample(Form form) {
        String sample = form.text("sample");
        if (sample.equals("students")) {
            return importFile(Path.of("sample-data", "students.csv"), true);
        } else if (sample.equals("students-with-errors")) {
            return importFile(Path.of("sample-data", "students-with-errors.csv"), true);
        } else if (sample.equals("companies")) {
            return importFile(Path.of("sample-data", "companies.csv"), false);
        }
        throw new IllegalArgumentException("Unknown sample file: " + sample);
    }

    /** The page sends the text of a chosen file; it is saved in the data folder and imported from there. */
    private Object importUpload(Form form) {
        String type = form.text("type");
        if (!type.equals("students") && !type.equals("companies")) {
            throw new IllegalArgumentException("Choose whether the file holds students or companies");
        }
        Path file = manager.getDataDir().resolve("uploaded-" + type + ".csv");
        try {
            Files.writeString(file, form.text("csv"), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new PlaceWiseException("Cannot save the uploaded file: " + e.getMessage(), e);
        }
        return importFile(file, type.equals("students"));
    }

    private Object importFile(Path file, boolean students) {
        Path rejectsFile = manager.getDataDir().resolve("rejects.csv");
        ImportSummary summary;
        if (students) {
            summary = manager.importStudents(file, rejectsFile);
        } else {
            summary = manager.importCompanies(file, rejectsFile);
        }
        List<List<String>> rejectedRows = new ArrayList<>();
        if (summary.rejectsFile != null) { // a rejects file is only written when something was refused
            try {
                List<String> lines = Files.readAllLines(summary.rejectsFile, StandardCharsets.UTF_8);
                for (int i = 1; i < lines.size(); i++) { // line 0 is the header
                    rejectedRows.add(CsvFile.parseLine(lines.get(i)));
                }
            } catch (IOException e) {
                throw new PlaceWiseException("Cannot read " + summary.rejectsFile + ": " + e.getMessage(), e);
            }
        }
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("message", summary.describe());
        json.put("dataRows", summary.dataRows);
        json.put("imported", summary.imported);
        json.put("rejected", summary.rejected);
        json.put("rejectsFile", summary.rejectsFile);
        json.put("rejectedRows", rejectedRows);
        return json;
    }

    // ------------------------------------------------------------------ turning objects into maps

    private static Map<String, Object> message(String text) {
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("message", text);
        return json;
    }

    private static Map<String, Object> studentJson(Student student) {
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("rollNo", student.getRollNo());
        json.put("name", student.getName());
        json.put("branch", student.getBranch());
        json.put("semester", student.getSemester());
        json.put("cgpa", student.getCgpa());
        json.put("activeBacklogs", student.getActiveBacklogs());
        json.put("email", student.getEmail());
        return json;
    }

    private static List<Map<String, Object>> studentList(List<Student> students) {
        List<Map<String, Object>> json = new ArrayList<>();
        for (Student student : students) {
            json.add(studentJson(student));
        }
        return json;
    }

    private static Map<String, Object> companyJson(Company company) {
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("id", company.getId());
        json.put("name", company.getName());
        json.put("minCgpa", company.getMinCgpa());
        json.put("maxBacklogs", company.getMaxBacklogs());
        json.put("branches", company.getAllowedBranches());
        json.put("branchesLabel", company.branchesLabel());
        json.put("packageLpa", company.getPackageLpa());
        json.put("seats", company.getSeats());
        return json;
    }

    private static List<Map<String, Object>> companyList(List<Company> companies) {
        List<Map<String, Object>> json = new ArrayList<>();
        for (Company company : companies) {
            json.add(companyJson(company));
        }
        return json;
    }

    private static List<String> names(List<Company> companies) {
        List<String> names = new ArrayList<>();
        for (Company company : companies) {
            names.add(company.getName());
        }
        return names;
    }
}

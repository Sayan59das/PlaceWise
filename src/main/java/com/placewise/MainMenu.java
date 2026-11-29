package com.placewise;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The terminal version. The screens only ask questions, call the PlacementManager and print the answer:
 * they contain no rules. An error inside a screen prints "Error: ..." and returns to this main menu.
 */
public class MainMenu {

    private static final BigDecimal MAX_PACKAGE = new BigDecimal("1000");
    private static final BigDecimal TEN = new BigDecimal("10.00");

    private final ConsoleInput in;
    private final PlacementManager manager;
    private final DriveMenu driveMenu;
    private final ReportMenu reportMenu;

    public MainMenu(ConsoleInput in, PlacementManager manager) {
        this.in = in;
        this.manager = manager;
        this.driveMenu = new DriveMenu(in, manager);
        this.reportMenu = new ReportMenu(in, manager);
    }

    public void run() {
        try {
            int choice = -1;
            while (choice != 0) {
                printMenu();
                choice = in.integer("Choose", 0, 9);
                dispatch(choice);
            }
        } catch (ConsoleInput.InputEnded e) {
            in.println("Input ended - shutting down.");
        }
        in.println("Goodbye.");
    }

    private void printMenu() {
        in.blank();
        in.println("===== PlaceWise - Student Placement Eligibility Checker =====");
        in.println(" 1. Students");
        in.println(" 2. Companies");
        in.println(" 3. Check eligibility");
        in.println(" 4. Eligible and ranked lists");
        in.println(" 5. Explain why a student is not eligible");
        in.println(" 6. What-if simulator");
        in.println(" 7. Placement drive simulation (threads)");
        in.println(" 8. Reports and export");
        in.println(" 9. Import CSV");
        in.println(" 0. Exit");
    }

    /** Runs one menu choice. Errors are shown here, so the program always comes back to the main menu. */
    private void dispatch(int choice) {
        try {
            switch (choice) {
                case 1:
                    studentsMenu();
                    break;
                case 2:
                    companiesMenu();
                    break;
                case 3:
                    eligibilityMenu();
                    break;
                case 4:
                    listsMenu();
                    break;
                case 5:
                    explain();
                    break;
                case 6:
                    whatIf();
                    break;
                case 7:
                    driveMenu.run();
                    break;
                case 8:
                    reportMenu.run();
                    break;
                case 9:
                    importMenu();
                    break;
                default:
                    break; // 0: nothing to do, the loop ends
            }
        } catch (PlaceWiseException e) {
            in.println("Error: " + e.getMessage());
        } catch (ConsoleInput.InputEnded e) {
            throw e; // not an error: the input is over, let run() shut down
        } catch (RuntimeException e) {
            in.println("Unexpected problem (" + e.getClass().getSimpleName() + "): " + e.getMessage());
        }
    }

    /** Shows the companies and asks for an id. Also used by the report menu. */
    static Company pickCompany(ConsoleInput in, PlacementManager manager) {
        List<Company> companies = manager.listCompanies();
        if (companies.isEmpty()) {
            throw new PlaceWiseException("There are no companies yet - add one first");
        }
        in.println(Report.companyTable(companies));
        return manager.getCompany(in.integer("Company id", 1, Integer.MAX_VALUE));
    }

    // ------------------------------------------------------------------ 1. students

    private void studentsMenu() {
        int choice = -1;
        while (choice != 0) {
            choice = in.choose("Students", List.of("Add a student", "Update a student", "Delete a student",
                    "Search by roll number", "Search by name", "List all students"));
            if (choice == 1) {
                addStudent();
            } else if (choice == 2) {
                updateStudent();
            } else if (choice == 3) {
                deleteStudent();
            } else if (choice == 4) {
                Student student = manager.getStudent(in.text("Roll number"));
                in.println(Report.studentTable("Student " + student.getRollNo(), List.of(student)));
            } else if (choice == 5) {
                List<Student> found = manager.searchStudents(in.text("Part of the name"));
                if (found.isEmpty()) {
                    in.println("No student matches.");
                } else {
                    in.println(Report.studentTable("Matching students", found));
                }
            } else if (choice == 6) {
                listStudents();
            }
        }
    }

    private void addStudent() {
        String rollNo = in.text("Roll number");
        String name = in.text("Name");
        String branch = in.text("Branch (for example CSE)");
        int semester = in.integer("Semester", 1, 8);
        BigDecimal cgpa = in.decimal("CGPA", Student.MIN_CGPA, Student.MAX_CGPA);
        int backlogs = in.integer("Active backlogs", 0, 99);
        String email = in.text("Email (optional)", "");
        Student saved = manager.addStudent(new Student(rollNo, name, branch, semester, cgpa, backlogs, email));
        in.println("Added " + saved.getRollNo() + " - " + saved.getName() + ".");
    }

    private void updateStudent() {
        Student old = manager.getStudent(in.text("Roll number to update"));
        in.println("Press Enter to keep the current value.");
        String name = in.text("Name", old.getName());
        String branch = in.text("Branch", old.getBranch());
        int semester = in.integer("Semester", 1, 8, old.getSemester());
        BigDecimal cgpa = in.decimal("CGPA", Student.MIN_CGPA, Student.MAX_CGPA, old.getCgpa());
        int backlogs = in.integer("Active backlogs", 0, 99, old.getActiveBacklogs());
        String email = in.text("Email", old.getEmailOrBlank());
        Student changed = new Student(old.getRollNo(), name, branch, semester, cgpa, backlogs, email);
        manager.updateStudent(changed);
        in.println("Updated " + changed.getRollNo() + ".");
    }

    private void deleteStudent() {
        Student student = manager.getStudent(in.text("Roll number to delete"));
        if (in.confirm("Delete " + student.getRollNo() + " - " + student.getName() + "?")) {
            manager.deleteStudent(student.getRollNo());
            in.println("Deleted.");
        } else {
            in.println("Nothing deleted.");
        }
    }

    private void listStudents() {
        in.println("Sort by: " + Arrays.toString(SortField.values()));
        String answer = in.text("Sort field (Enter = ROLL_NO)", "ROLL_NO");
        SortField sort = SortField.parse(answer);
        if (sort == null) {
            in.println("'" + answer + "' is not a sort field; using ROLL_NO.");
            sort = SortField.ROLL_NO;
        }
        List<Student> all = manager.listStudents(sort);
        if (all.isEmpty()) {
            in.println("There are no students yet.");
        } else {
            in.println(Report.studentTable("Students by " + sort, all));
        }
    }

    // ------------------------------------------------------------------ 2. companies

    private void companiesMenu() {
        int choice = -1;
        while (choice != 0) {
            choice = in.choose("Companies", List.of("Add a company", "Update a company", "Delete a company",
                    "List companies"));
            if (choice == 1) {
                addCompany();
            } else if (choice == 2) {
                updateCompany();
            } else if (choice == 3) {
                deleteCompany();
            } else if (choice == 4) {
                List<Company> all = manager.listCompanies();
                if (all.isEmpty()) {
                    in.println("There are no companies yet.");
                } else {
                    in.println(Report.companyTable(all));
                }
            }
        }
    }

    /** "CSE, IT" or "cse;it" or "CSE IT" all give {CSE, IT}. */
    static Set<String> parseBranches(String text) {
        Set<String> branches = new HashSet<>();
        for (String branch : text.split("[,;|\\s]+")) {
            if (!branch.isBlank()) {
                branches.add(branch);
            }
        }
        return branches;
    }

    private void addCompany() {
        String name = in.text("Company name");
        BigDecimal minCgpa = in.decimal("Minimum CGPA", Student.MIN_CGPA, Student.MAX_CGPA);
        int maxBacklogs = in.integer("Maximum active backlogs allowed", 0, 99);
        Set<String> branches = parseBranches(in.text("Allowed branches, comma separated (Enter = all)", ""));
        BigDecimal pay = in.decimal("Package in LPA", BigDecimal.ZERO, MAX_PACKAGE);
        int seats = in.integer("Seats", 1, 100_000);
        Company saved = manager.addCompany(new Company(0, name, minCgpa, maxBacklogs, branches, pay, seats));
        in.println("Added company " + saved.getId() + " - " + saved.getName() + ".");
    }

    private void updateCompany() {
        Company old = pickCompany(in, manager);
        in.println("Press Enter to keep the current value.");
        String name = in.text("Name", old.getName());
        BigDecimal minCgpa = in.decimal("Minimum CGPA", Student.MIN_CGPA, Student.MAX_CGPA, old.getMinCgpa());
        int maxBacklogs = in.integer("Maximum active backlogs allowed", 0, 99, old.getMaxBacklogs());
        Set<String> branches = old.getAllowedBranches();
        String answer = in.text("Allowed branches (currently " + old.branchesLabel()
                + "; Enter = keep, 'all' = every branch)", "");
        if (answer.equalsIgnoreCase("all")) {
            branches = new HashSet<>();
        } else if (!answer.isEmpty()) {
            branches = parseBranches(answer);
        }
        BigDecimal pay = in.decimal("Package in LPA", BigDecimal.ZERO, MAX_PACKAGE, old.getPackageLpa());
        int seats = in.integer("Seats", 1, 100_000, old.getSeats());
        Company changed = new Company(old.getId(), name, minCgpa, maxBacklogs, branches, pay, seats);
        manager.updateCompany(changed);
        in.println("Updated company " + changed.getId() + ".");
    }

    private void deleteCompany() {
        Company company = pickCompany(in, manager);
        if (in.confirm("Delete " + company.getName() + " (and its applications)?")) {
            manager.deleteCompany(company.getId());
            in.println("Deleted.");
        } else {
            in.println("Nothing deleted.");
        }
    }

    // ------------------------------------------------------------------ 3. eligibility

    private void eligibilityMenu() {
        int choice = -1;
        while (choice != 0) {
            choice = in.choose("Check eligibility", List.of("One student, one company",
                    "One student, all companies", "All students, one company"));
            if (choice == 1) {
                String roll = in.text("Student roll number");
                long companyId = pickCompany(in, manager).getId();
                show(manager.check(roll, companyId));
            } else if (choice == 2) {
                List<EligibilityResult> results = manager.checkAgainstAllCompanies(in.text("Student roll number"));
                if (results.isEmpty()) {
                    in.println("There are no companies yet.");
                }
                for (EligibilityResult result : results) {
                    show(result);
                }
                in.println("Eligible for " + countEligible(results) + " of " + results.size() + " companies.");
            } else if (choice == 3) {
                long companyId = pickCompany(in, manager).getId();
                List<EligibilityResult> results = manager.checkAllStudents(companyId);
                for (EligibilityResult result : results) {
                    show(result);
                }
                in.println("Eligible: " + countEligible(results) + " of " + results.size() + " students.");
            }
        }
    }

    private static int countEligible(List<EligibilityResult> results) {
        int count = 0;
        for (EligibilityResult result : results) {
            if (result.eligible) {
                count++;
            }
        }
        return count;
    }

    private void show(EligibilityResult result) {
        in.println(result.student.getRollNo() + " (" + result.student.getName() + ") vs " + result.company.getName()
                + ": " + result.describe());
    }

    // ------------------------------------------------------------------ 4. eligible and ranked lists

    private void listsMenu() {
        Company company = pickCompany(in, manager);
        long id = company.getId();
        String branch = in.text("Only this branch (Enter = any)", "");
        BigDecimal minCgpa = in.optionalDecimal("Only students with at least this CGPA", Student.MIN_CGPA,
                Student.MAX_CGPA);
        int choice = -1;
        while (choice != 0) {
            choice = in.choose("Lists for " + company.getName(), List.of("Eligible students",
                    "Ranked eligible students", "Top N", "Browse page by page"));
            if (choice == 1) {
                List<Student> students = manager.eligibleStudents(id, branch, minCgpa);
                if (students.isEmpty()) {
                    in.println("No eligible students match.");
                } else {
                    in.println(Report.studentTable("Eligible for " + company.getName(), students));
                }
            } else if (choice == 2) {
                List<Student> ranked = manager.ranked(id, branch, minCgpa);
                if (ranked.isEmpty()) {
                    in.println("No eligible students match.");
                } else {
                    in.println(Report.rankedTable("Ranked for " + company.getName(), ranked, 1));
                }
            } else if (choice == 3) {
                int n = in.integer("How many top students", 1, 100_000);
                List<Student> top = manager.top(id, branch, minCgpa, n);
                if (top.isEmpty()) {
                    in.println("No eligible students match.");
                } else {
                    in.println(Report.rankedTable("Top " + n + " for " + company.getName(), top, 1));
                }
            } else if (choice == 4) {
                browsePages(company, branch, minCgpa);
            }
        }
    }

    private void browsePages(Company company, String branch, BigDecimal minCgpa) {
        int size = in.integer("Students per page", 1, 1_000, 10);
        int page = 1;
        while (true) {
            List<Student> students = manager.page(company.getId(), branch, minCgpa, page, size);
            if (students.isEmpty()) {
                if (page == 1) {
                    in.println("No eligible students match.");
                    return;
                }
                in.println("That page is empty.");
                page--;
            } else {
                int firstRank = (page - 1) * size + 1;
                in.println(Report.rankedTable("Page " + page + " for " + company.getName(), students, firstRank));
            }
            String command = in.text("[n]ext, [p]revious, [q]uit", "q").toLowerCase(Locale.ROOT);
            if (command.startsWith("n")) {
                page++;
            } else if (command.startsWith("p")) {
                page = Math.max(1, page - 1);
            } else if (command.startsWith("q")) {
                return;
            } else {
                in.println("Please type n, p or q.");
            }
        }
    }

    // ------------------------------------------------------------------ 5. why not eligible, 6. what-if

    private void explain() {
        Student student = manager.getStudent(in.text("Student roll number"));
        List<Company> companies = manager.listCompanies();
        if (companies.isEmpty()) {
            in.println("There are no companies yet.");
            return;
        }
        in.println("Why " + student.getRollNo() + " (" + student.getName() + ", CGPA " + student.getCgpa() + ", "
                + student.getActiveBacklogs() + " backlog(s), " + student.getBranch() + ") is rejected:");
        List<Explanation> rejections = manager.explainRejections(student, companies);
        if (rejections.isEmpty()) {
            in.println("Not rejected anywhere: eligible for all " + companies.size() + " companies.");
        }
        for (Explanation explanation : rejections) {
            in.println("  " + explanation.company.getName() + ": " + explanation.summary());
        }
        long eligible = companies.size() - rejections.size();
        if (eligible > 0 && !rejections.isEmpty()) {
            in.println("Eligible for the other " + eligible + " company(ies).");
        }
    }

    private void whatIf() {
        Student student = manager.getStudent(in.text("Student roll number"));
        BigDecimal increase = in.decimal("CGPA increase", BigDecimal.ZERO, TEN, BigDecimal.ZERO);
        int cleared = in.integer("Backlogs cleared", 0, 99, 0);
        List<Company> companies = manager.listCompanies();
        WhatIfResult result = manager.whatIf(student, companies, increase, cleared);
        in.println("Scenario: CGPA " + student.getCgpa() + " -> " + result.scenario.getCgpa() + ", backlogs "
                + student.getActiveBacklogs() + " -> " + result.scenario.getActiveBacklogs()
                + " (your stored record is not changed).");
        in.println("Already eligible: " + names(result.alreadyEligible));
        in.println("Newly unlocked:   " + names(result.newlyUnlocked));
        in.println("Still blocked:    " + names(result.stillBlocked));
        if (!companies.isEmpty() && in.confirm("Also show how many students would unlock each company?")) {
            Map<String, Long> unlocks = manager.cohortUnlocks(companies, increase, cleared);
            for (Map.Entry<String, Long> entry : unlocks.entrySet()) {
                in.println("  " + entry.getKey() + ": " + entry.getValue() + " newly eligible student(s)");
            }
        }
    }

    private static String names(List<Company> companies) {
        if (companies.isEmpty()) {
            return "(none)";
        }
        List<String> names = new ArrayList<>();
        for (Company company : companies) {
            names.add(company.getName());
        }
        return String.join(", ", names);
    }

    // ------------------------------------------------------------------ 9. import

    private void importMenu() {
        int choice = -1;
        while (choice != 0) {
            choice = in.choose("Import CSV", List.of("Import students", "Import companies"));
            if (choice == 1) {
                Path file = in.path("CSV file with students", Path.of("sample-data", "students.csv"));
                Path rejects = in.path("Where to write rejected rows", manager.getDataDir().resolve("rejects.csv"));
                in.println(manager.importStudents(file, rejects).describe());
            } else if (choice == 2) {
                Path file = in.path("CSV file with companies", Path.of("sample-data", "companies.csv"));
                Path rejects = in.path("Where to write rejected rows", manager.getDataDir().resolve("rejects.csv"));
                in.println(manager.importCompanies(file, rejects).describe());
            }
        }
    }
}

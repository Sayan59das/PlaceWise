package com.placewise;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static com.placewise.TestData.company;
import static com.placewise.TestData.student;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** PlacementManager: what the terminal and the web page call. */
class ManagerTest {

    private static final String HEADER = "rollNo,name,branch,semester,cgpa,activeBacklogs,email";

    @TempDir
    Path tmp;

    private PlacementManager app;

    @BeforeEach
    void setUp() {
        app = new PlacementManager(new MemoryStorage(), tmp.resolve("data"));
    }

    @AfterEach
    void tearDown() {
        app.close();
    }

    private void seed() {
        app.addStudent(student("R1", "Asha", "CSE", "9.10", 0));
        app.addStudent(student("R2", "Bo", "CSE", "8.00", 1));
        app.addStudent(student("R3", "Cy", "IT", "8.60", 0));
        app.addStudent(student("R4", "Di", "ECE", "6.50", 3));
        app.addCompany(company("Acme", "8.00", 1, 2, "CSE", "IT"));
        app.addCompany(company("Open", "6.00", 5, 5));
    }

    private static List<String> rolls(List<Student> students) {
        List<String> rolls = new ArrayList<>();
        for (Student s : students) {
            rolls.add(s.getRollNo());
        }
        return rolls;
    }

    private List<String> auditLines() throws IOException {
        return Files.readAllLines(tmp.resolve("data/audit.log"));
    }

    private Path file(String name, String... lines) throws IOException {
        Path path = tmp.resolve(name);
        Files.writeString(path, String.join("\n", lines) + "\n");
        return path;
    }

    // ------------------------------------------------------------------ students and companies

    @Test
    void addValidatesAndRejectsDuplicates() {
        app.addStudent(student("r1", "Asha", "CSE", "9", 0));
        assertThat(app.getStudent(" R1 ").getName()).isEqualTo("Asha");
        assertThatThrownBy(() -> app.addStudent(student("R1", "Other", "IT", "5", 0)))
                .hasMessage("Roll number already exists: R1");
        assertThatThrownBy(() -> app.addStudent(student("R9", "Bad", "CSE", "11", 0)))
                .hasMessage("Invalid student: CGPA must be between 0.00 and 10.00");
        assertThat(app.findStudent("R9")).isNull();
    }

    @Test
    void updateDeleteAndGetReportMissingStudents() {
        app.addStudent(student("R1", "Asha", "CSE", "9", 0));
        app.updateStudent(student("R1", "Asha Rao", "IT", "9.5", 1));
        assertThat(app.getStudent("R1").getName()).isEqualTo("Asha Rao");
        assertThatThrownBy(() -> app.updateStudent(student("R2", "X", "IT", "5", 0)))
                .hasMessage("No student with roll number R2");
        assertThatThrownBy(() -> app.updateStudent(student("R1", "X", "IT", "55", 0))).hasMessageStartingWith("Invalid student");
        app.deleteStudent("r1");
        assertThat(app.findStudent("R1")).isNull();
        assertThatThrownBy(() -> app.deleteStudent("r1")).hasMessage("No student with roll number R1");
        assertThatThrownBy(() -> app.getStudent(" x9 ")).hasMessage("No student with roll number X9");
    }

    @Test
    void searchIgnoresCaseAndSortsByNameAndListUsesTheSortField() {
        seed();
        app.addStudent(student("R5", "Basanti", "CSE", "7", 0));
        assertThat(app.searchStudents("  a ")).extracting(Student::getName).containsExactly("Asha", "Basanti");
        assertThat(app.searchStudents("ZZZ")).isEmpty();
        assertThat(app.searchStudents("")).hasSize(5);
        assertThat(rolls(app.listStudents(SortField.CGPA))).containsExactly("R1", "R3", "R2", "R5", "R4");
        assertThat(rolls(app.listStudents(SortField.BACKLOGS))).containsExactly("R1", "R3", "R5", "R2", "R4");
    }

    @Test
    void companyCrudValidationAndMessages() {
        Company saved = app.addCompany(company("Acme", "7.5", 1, 3, "CSE"));
        assertThat(saved.getId()).isEqualTo(1);
        app.updateCompany(company(saved.getId(), "Acme Ltd", "8", 0, 4));
        assertThat(app.listCompanies()).extracting(Company::getName).containsExactly("Acme Ltd");
        assertThatThrownBy(() -> app.addCompany(company("", "11", 0, 0))).hasMessageStartingWith("Invalid company: ");
        assertThatThrownBy(() -> app.getCompany(99)).hasMessage("No company with id 99");
        assertThatThrownBy(() -> app.deleteCompany(99)).hasMessage("No company with id 99");
        assertThatThrownBy(() -> app.updateCompany(company(99, "X", "7", 0, 1))).hasMessage("No company with id 99");
        assertThatThrownBy(() -> app.addCompany(company("acme ltd", "7", 0, 1)))
                .hasMessage("Invalid company: Company name already exists: acme ltd");
        app.deleteCompany(saved.getId());
        assertThat(app.listCompanies()).isEmpty();
    }

    // ------------------------------------------------------------------ eligibility and lists

    @Test
    void everyEligibilityCheckIsAudited() throws IOException {
        seed();
        assertThat(app.check("R2", 1).eligible).isTrue();  // 8.00 == min, 1 backlog == max
        assertThat(app.check("R4", 1).eligible).isFalse();
        assertThat(app.checkAgainstAllCompanies("R4")).extracting(r -> r.eligible).containsExactly(false, true);
        List<EligibilityResult> allToOne = app.checkAllStudents(1);
        assertThat(allToOne).extracting(r -> r.student.getRollNo()).containsExactly("R1", "R2", "R3", "R4");
        assertThat(allToOne).extracting(r -> r.eligible).containsExactly(true, true, true, false);
        List<String> lines = auditLines();
        assertThat(lines).hasSize(8).allMatch(l -> l.contains(" | ELIGIBILITY_CHECK | "));
        assertThat(lines.get(0)).endsWith("| R2 vs Acme -> ELIGIBLE");
        assertThat(lines.get(1)).endsWith("| R4 vs Acme -> NOT ELIGIBLE");
        assertThatThrownBy(() -> app.check("NOPE", 1)).hasMessage("No student with roll number NOPE");
        assertThatThrownBy(() -> app.check("R1", 999)).hasMessage("No company with id 999");
        assertThatThrownBy(() -> app.checkAllStudents(999)).hasMessage("No company with id 999");
    }

    @Test
    void eligibleListsHonourTheBranchAndCgpaFilters() {
        seed();
        assertThat(rolls(app.eligibleStudents(1, null, null))).containsExactly("R1", "R2", "R3");
        assertThat(rolls(app.eligibleStudents(1, " cse ", null))).containsExactly("R1", "R2");
        assertThat(rolls(app.eligibleStudents(1, "  ", new BigDecimal("8.60")))).containsExactly("R1", "R3");
        assertThat(app.eligibleStudents(1, "IT", new BigDecimal("9"))).isEmpty();
    }

    @Test
    void rankedTopAndPageFollowTheRankingRules() {
        seed();
        assertThat(rolls(app.ranked(2, null, null))).containsExactly("R1", "R3", "R2", "R4");
        assertThat(rolls(app.top(2, null, null, 2))).containsExactly("R1", "R3");
        assertThat(rolls(app.top(2, null, null, 99))).hasSize(4);
        assertThat(rolls(app.page(2, null, null, 1, 3))).containsExactly("R1", "R3", "R2");
        assertThat(rolls(app.page(2, null, null, 2, 3))).containsExactly("R4");
        assertThat(app.page(2, null, null, 3, 3)).isEmpty();
        assertThat(app.page(2, null, null, Integer.MAX_VALUE, Integer.MAX_VALUE)).isEmpty(); // no overflow
        assertThatThrownBy(() -> app.page(2, null, null, 0, 3)).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("page and pageSize must be at least 1");
        assertThatThrownBy(() -> app.top(2, null, null, -1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> app.ranked(999, null, null)).hasMessage("No company with id 999");
    }

    // ------------------------------------------------------------------ import

    @Test
    void studentImportStoresGoodRowsAndWritesRejectsWithExactLineNumbers() throws IOException {
        app.addStudent(student("R2", "Existing", "CSE", "7", 0));
        Path in = file("students.csv", HEADER, "R1,Asha,CSE,4,8.5,0,", "R2,Clash,IT,4,8,0,", "R3,Bad,CSE,4,abc,0,",
                "R4,Dee,IT,4,9,0,");
        Path rejects = tmp.resolve("rejects.csv");
        ImportSummary summary = app.importStudents(in, rejects);
        assertThat(summary.dataRows).isEqualTo(4);
        assertThat(summary.imported).isEqualTo(2);
        assertThat(summary.rejected).isEqualTo(2);
        assertThat(summary.rejectsFile).isEqualTo(rejects);
        assertThat(summary.describe()).isEqualTo("Imported 2 of 4 rows; 2 rejected (see " + rejects + ")");
        assertThat(rolls(app.listStudents(SortField.ROLL_NO))).containsExactly("R1", "R2", "R4");
        assertThat(app.getStudent("R2").getName()).isEqualTo("Existing"); // the clash did not overwrite
        List<String> lines = Files.readAllLines(rejects);
        assertThat(lines).containsExactly("line,reason,row", "3,roll number R2 already exists,\"R2,Clash,IT,4,8,0,\"",
                "4,CGPA 'abc' is not a number,\"R3,Bad,CSE,4,abc,0,\"");
    }

    @Test
    void aCleanImportWritesNoRejectsFileAndAMissingFileIsAnError() throws IOException {
        Path rejects = tmp.resolve("rejects.csv");
        ImportSummary summary = app.importStudents(file("ok.csv", HEADER, "R1,Asha,CSE,4,8.5,0,"), rejects);
        assertThat(summary.rejectsFile).isNull();
        assertThat(summary.describe()).isEqualTo("Imported 1 of 1 rows; 0 rejected");
        assertThat(rejects).doesNotExist();
        assertThatThrownBy(() -> app.importStudents(tmp.resolve("missing.csv"), rejects)).hasMessageStartingWith("File not found");
        assertThatThrownBy(() -> app.importCompanies(tmp.resolve("missing.csv"), rejects)).hasMessageStartingWith("File not found");
    }

    @Test
    void ifTheStorageRefusesTheBatchNothingIsImportedAndTheUserIsTold() throws IOException {
        MemoryStorage failing = new MemoryStorage() {
            @Override
            public synchronized void addStudents(List<Student> newStudents) {
                throw new PlaceWiseException("disk on fire");
            }
        };
        PlacementManager broken = new PlacementManager(failing, tmp.resolve("other"));
        assertThatThrownBy(() -> broken.importStudents(file("s.csv", HEADER, "R1,Asha,CSE,4,8.5,0,"), tmp.resolve("r.csv")))
                .isInstanceOf(PlaceWiseException.class).hasMessage("Nothing was imported: disk on fire");
        assertThat(failing.allStudents()).isEmpty();
        broken.close();
    }

    @Test
    void companyImportRejectsNameClashesRowByRow() throws IOException {
        app.addCompany(company("Acme", "7", 0, 1));
        Path in = file("c.csv", "name,minCgpa,maxBacklogs,allowedBranches,packageLpa,seats", "ACME,7,0,,5,2",
                "Beta,8,1,CSE|IT,9,3", "Gamma,7,0,,5,x");
        ImportSummary summary = app.importCompanies(in, tmp.resolve("rc.csv"));
        assertThat(summary.imported).isEqualTo(1);
        assertThat(summary.rejected).isEqualTo(2);
        assertThat(app.listCompanies()).extracting(Company::getName).containsExactly("Acme", "Beta");
        List<String> lines = Files.readAllLines(tmp.resolve("rc.csv"));
        assertThat(lines.get(1)).isEqualTo("2,Invalid company: Company name already exists: ACME,\"ACME,7,0,,5,2\"");
        assertThat(lines.get(2)).isEqualTo("4,seats 'x' is not a whole number,\"Gamma,7,0,,5,x\"");
    }

    // ------------------------------------------------------------------ reports and export

    @Test
    void exportAllWritesEveryReportInBothFormats() throws IOException {
        seed();
        List<Path> files = app.exportAllReports(tmp.resolve("reports"));
        assertThat(files).hasSize(12); // (2 companies x 2 lists + branch + overall) x 2 formats
        assertThat(files.get(0).getFileName().toString()).isEqualTo("eligible-Acme.txt");
        assertThat(files.get(11).getFileName().toString()).isEqualTo("overall-summary.csv");
        for (Path f : files) {
            assertThat(f).isNotEmptyFile();
        }
        assertThat(Files.readString(tmp.resolve("reports/ranked-Acme.csv"))).isEqualTo("""
                Rank,Roll No,Name,Branch,Semester,CGPA,Backlogs
                1,R1,Asha,CSE,6,9.10,0
                2,R3,Cy,IT,6,8.60,0
                3,R2,Bo,CSE,6,8.00,1
                """);
        assertThat(Files.readString(tmp.resolve("reports/branch-summary.csv"))).isEqualTo("""
                Branch,Students,Average CGPA,Highest CGPA
                CSE,2,8.55,9.10
                ECE,1,6.50,6.50
                IT,1,8.60,8.60
                """);
    }

    @Test
    void exportedStudentsAndCompaniesCanBeImportedAgain() {
        seed();
        assertThat(app.exportStudents(tmp.resolve("s.csv"))).isEqualTo(4);
        assertThat(app.exportCompanies(tmp.resolve("c.csv"))).isEqualTo(2);
        PlacementManager fresh = new PlacementManager(new MemoryStorage(), tmp.resolve("fresh"));
        assertThat(fresh.importStudents(tmp.resolve("s.csv"), tmp.resolve("r.csv")).imported).isEqualTo(4);
        assertThat(fresh.importCompanies(tmp.resolve("c.csv"), tmp.resolve("r2.csv")).imported).isEqualTo(2);
        List<String> before = new ArrayList<>();
        for (Student s : app.listStudents(SortField.ROLL_NO)) {
            before.add(StorageTest.text(s));
        }
        List<String> after = new ArrayList<>();
        for (Student s : fresh.listStudents(SortField.ROLL_NO)) {
            after.add(StorageTest.text(s));
        }
        assertThat(after).isEqualTo(before);
        fresh.close();
    }

    // ------------------------------------------------------------------ drives through the manager

    @Test
    @Timeout(60)
    void aGeneratedDriveSavesNothingAndAStoredDriveReplacesTheApplications() {
        PlacementDrive generated = app.runGeneratedDrive(30, 3, 4, 2, 11, null);
        assertThat(generated.getSavedNote()).isEqualTo("Generated data: results are shown but not saved");
        assertThat(generated.checkInvariants()).isEmpty();
        assertThat(app.overallSummary().applications).isZero();

        assertThatThrownBy(() -> app.runStoredDrive(4, 42, null))
                .hasMessage("Add at least one student and one company first (or import the sample data)");
        assertThatThrownBy(() -> app.runStoredDrive(99, 42, null)).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("recruiters must be between 1 and 64"); // checked before the empty data
        seed();
        PlacementDrive stored = app.runStoredDrive(3, 5, null);
        assertThat(stored.getSavedNote()).isEqualTo("Results saved (the stored applications were replaced)");
        PlacementSummary summary = app.overallSummary();
        assertThat(summary.applications).isPositive();
        assertThat(summary.selected).isEqualTo(stored.count(ApplicationStatus.SELECTED));
        assertThatThrownBy(() -> app.runGeneratedDrive(0, 3, 4, 2, 1, null))
                .hasMessage("students must be between 1 and 100000");
    }

    // ------------------------------------------------------------------ audit backup and closing

    @Test
    void backupAndCloseWorkTogether() throws IOException {
        seed();
        app.check("R1", 1);
        Path backup = app.backupAudit();
        assertThat(backup).isEqualTo(tmp.resolve("data/audit-backup.log"));
        assertThat(Files.readAllLines(backup)).hasSize(1);
        assertThat(app.storageDescription()).isEqualTo("in-memory (data is lost on exit)");
        assertThat(app.getDataDir()).isEqualTo(tmp.resolve("data"));
    }
}

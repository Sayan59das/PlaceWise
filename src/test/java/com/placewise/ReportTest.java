package com.placewise;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static com.placewise.TestData.company;
import static com.placewise.TestData.student;
import static org.assertj.core.api.Assertions.assertThat;

class ReportTest {

    @TempDir
    Path tmp;

    private final Company acme = company(1, "Acme", "7", 0, 2);
    private final List<Student> students = List.of(student("R2", "Bo", "IT", "8.00", 0),
            student("R1", "Asha, Jr", "CSE", "9.10", 0));

    @Test
    void textAlignsColumnsAndCountsRows() {
        assertThat(Report.eligibleList(acme, students).toText()).isEqualTo("""
                Eligible students - Acme
                ========================

                Roll No  Name      Branch  Semester  CGPA  Backlogs
                -------  --------  ------  --------  ----  --------
                R1       Asha, Jr  CSE     6         9.10  0
                R2       Bo        IT      6         8.00  0

                2 rows
                """);
    }

    @Test
    void textHandlesEmptyAndSingleRowTables() {
        String empty = new Report("Nothing", List.of("A", "B"), List.of()).toText();
        assertThat(empty).contains("0 rows").contains("A  B");
        String one = new Report("One", List.of("A"), List.of(List.of("x"))).toText();
        assertThat(one).contains("1 row\n").doesNotContain("1 rows");
    }

    @Test
    void csvQuotesCommasAndOmitsTheTitle() {
        assertThat(Report.eligibleList(acme, students).toCsv()).isEqualTo("""
                Roll No,Name,Branch,Semester,CGPA,Backlogs
                R1,"Asha, Jr",CSE,6,9.10,0
                R2,Bo,IT,6,8.00,0
                """);
    }

    @Test
    void rankedListHasARankColumnInRankingOrder() {
        List<Student> ranked = new ArrayList<>(students);
        Collections.sort(ranked);
        Report report = Report.rankedList(acme, ranked);
        assertThat(report.getHeaders()).startsWith("Rank", "Roll No");
        assertThat(report.getRows().get(0)).startsWith("1", "R1");
        assertThat(report.getRows().get(1)).startsWith("2", "R2");
        assertThat(report.getTitle()).isEqualTo("Ranked eligible students - Acme");
    }

    @Test
    void branchAndOverallSummaryTables() {
        Report branch = Report.branchSummary(Insights.branchSummaries(students));
        assertThat(branch.getRows()).containsExactly(List.of("CSE", "1", "9.10", "9.10"), List.of("IT", "1", "8.00", "8.00"));
        PlacementSummary summary = Insights.placementSummary(students, List.of(acme),
                List.of(new Application(students.get(1), acme, ApplicationStatus.SELECTED)), new EligibilityChecker());
        Report overall = Report.overallSummary(summary);
        assertThat(overall.getHeaders()).containsExactly("Metric", "Value");
        assertThat(overall.getRows().get(0)).containsExactly("Total students", "2");
        assertThat(overall.getRows()).contains(List.of("Placement percentage", "50.00%"));
        assertThat(overall.getRows()).hasSize(13);
    }

    @Test
    void writeSavesTheTextToTheNamedFileAndOverwrites() throws IOException {
        Path file = Report.eligibleList(acme, students).write(tmp.resolve("out/deep"), "eligible-Acme", true);
        assertThat(file).isEqualTo(tmp.resolve("out/deep/eligible-Acme.csv"));
        assertThat(Files.readString(file)).startsWith("Roll No,Name");
        new Report("T", List.of("A"), List.of(List.of("old"))).write(tmp, "r", true);
        new Report("T", List.of("A"), List.of(List.of("new"))).write(tmp, "r", true);
        assertThat(Files.readString(tmp.resolve("r.csv"))).isEqualTo("A\nnew\n");
        Path text = new Report("T", List.of("A"), List.of()).write(tmp, "t", false);
        assertThat(text.getFileName().toString()).isEqualTo("t.txt");
    }

    @Test
    void unsafeBaseNamesCannotEscapeTheReportFolder() {
        Path evil = new Report("T", List.of("A"), List.of()).write(tmp.resolve("reports"), "../../evil name", true);
        assertThat(evil.getParent()).isEqualTo(tmp.resolve("reports"));
        assertThat(evil.getFileName().toString()).isEqualTo(".._.._evil_name.csv");
        assertThat(Report.safeName("")).isEqualTo("report");
        assertThat(Report.safeName("..")).isEqualTo("report");
        assertThat(Report.safeName("a/b\\c:d")).isEqualTo("a_b_c_d");
    }

    @Test
    void screenTablesShowEmailRanksAndCompanies() {
        String table = Report.studentTable("S", List.of(new Student("R1", "Ann", "CSE", 3,
                new java.math.BigDecimal("8"), 0, "a@b.co")));
        assertThat(table).contains("Roll No  Name  Branch  Sem  CGPA  Backlogs  Email").contains("R1       Ann   CSE     3    8.00  0         a@b.co");
        String ranked = Report.rankedTable("P", students, 11);
        assertThat(ranked).contains("11    R2").contains("12    R1");
        assertThat(Report.companyTable(List.of(acme))).contains("Id  Name  Min CGPA  Max backlogs  Branches  Package LPA  Seats")
                .contains("1   Acme  7.00      0             ALL       10.00        2");
    }
}

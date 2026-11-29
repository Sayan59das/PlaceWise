package com.placewise;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static com.placewise.TestData.company;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CsvFileTest {

    private static final String HEADER = "rollNo,name,branch,semester,cgpa,activeBacklogs,email";

    @TempDir
    Path tmp;

    private Path write(String name, String... lines) throws IOException {
        Path file = tmp.resolve(name);
        Files.writeString(file, String.join("\n", lines) + "\n", StandardCharsets.UTF_8);
        return file;
    }

    private static List<Student> students(List<CsvRow> rows) {
        List<Student> good = new ArrayList<>();
        for (CsvRow row : rows) {
            if (!row.isRejected()) {
                good.add(row.student);
            }
        }
        return good;
    }

    private static List<CsvRow> rejected(List<CsvRow> rows) {
        List<CsvRow> bad = new ArrayList<>();
        for (CsvRow row : rows) {
            if (row.isRejected()) {
                bad.add(row);
            }
        }
        return bad;
    }

    // ------------------------------------------------------------------ one line

    @Test
    void parseLineSplitsKeepsEmptyFieldsAndHandlesQuotes() {
        assertThat(CsvFile.parseLine("a,b,c")).containsExactly("a", "b", "c");
        assertThat(CsvFile.parseLine("a,,c,")).containsExactly("a", "", "c", "");
        assertThat(CsvFile.parseLine(",")).containsExactly("", "");
        assertThat(CsvFile.parseLine("")).containsExactly("");
        assertThat(CsvFile.parseLine("R1,\"Rao, Asha\",CSE")).containsExactly("R1", "Rao, Asha", "CSE");
        assertThat(CsvFile.parseLine("\"say \"\"hi\"\"\",x")).containsExactly("say \"hi\"", "x");
        assertThat(CsvFile.parseLine("\"\",x")).containsExactly("", "x");
        assertThat(CsvFile.parseLine("ab\"cd,e")).containsExactly("ab\"cd", "e");
        assertThatThrownBy(() -> CsvFile.parseLine("a,\"b,c")).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("a quoted value is not closed");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', ignoreLeadingAndTrailingWhitespace = false,
            value = {"plain|plain", "has,comma|\"has,comma\"", "has\"quote|\"has\"\"quote\"", " lead|\" lead\"",
                    "trail |\"trail \""})
    void escapeAddsQuotesOnlyWhenNeeded(String raw, String expected) {
        assertThat(CsvFile.escape(raw)).isEqualTo(expected);
        assertThat(CsvFile.escape(null)).isEmpty();
        assertThat(CsvFile.escape("")).isEmpty();
    }

    @Test
    void formatThenParseGivesBackTheSameFieldsForAwkwardRandomText() {
        Random random = new Random(5);
        String alphabet = "ab ,\"\t;x1é";
        for (int round = 0; round < 2_000; round++) {
            List<String> fields = new ArrayList<>();
            int count = 1 + random.nextInt(5);
            for (int f = 0; f < count; f++) {
                StringBuilder text = new StringBuilder();
                int length = random.nextInt(8);
                for (int c = 0; c < length; c++) {
                    text.append(alphabet.charAt(random.nextInt(alphabet.length())));
                }
                fields.add(text.toString());
            }
            assertThat(CsvFile.parseLine(CsvFile.formatLine(fields))).as("fields %s", fields).isEqualTo(fields);
        }
    }

    // ------------------------------------------------------------------ whole files

    @Test
    void aValidFileIsFullyAccepted() throws IOException {
        List<CsvRow> rows = CsvFile.readStudents(write("ok.csv", HEADER, "R1,Asha Rao,cse,4,8.5,0,asha@uni.edu",
                "R2,Bo,IT,6,7.25,2,"));
        assertThat(rejected(rows)).isEmpty();
        assertThat(rows).hasSize(2);
        Student first = rows.get(0).student;
        assertThat(first.getRollNo()).isEqualTo("R1");
        assertThat(first.getBranch()).isEqualTo("CSE");
        assertThat(first.getCgpa()).isEqualTo(new BigDecimal("8.50"));
        assertThat(first.getEmail()).isEqualTo("asha@uni.edu");
        assertThat(rows.get(1).student.getEmail()).isNull();
        assertThat(rows.get(1).lineNumber).isEqualTo(3);
    }

    @Test
    void problemsWithTheWholeFileStopTheImport() throws IOException {
        assertThatThrownBy(() -> CsvFile.readStudents(tmp.resolve("nope.csv"))).isInstanceOf(PlaceWiseException.class)
                .hasMessageStartingWith("File not found: ");
        assertThatThrownBy(() -> CsvFile.readStudents(tmp)).hasMessageStartingWith("That is a folder, not a CSV file: ");
        Path empty = tmp.resolve("empty.csv");
        Files.createFile(empty);
        assertThatThrownBy(() -> CsvFile.readStudents(empty)).hasMessageStartingWith("The file is empty (no header line)");
        assertThatThrownBy(() -> CsvFile.readStudents(write("bad.csv", "id,name", "1,x")))
                .hasMessage("Unexpected header. Expected: " + HEADER + " but found: id,name");
        assertThatThrownBy(() -> CsvFile.readStudents(write("q.csv", "\"rollNo,name", "1,x")))
                .hasMessage("The header line is not valid CSV: a quoted value is not closed");
    }

    @Test
    void headerOnlyFileImportsNothingWithoutError() throws IOException {
        assertThat(CsvFile.readStudents(write("header.csv", HEADER))).isEmpty();
    }

    @Test
    void headerComparisonIgnoresCaseSpacesAndByteOrderMark() throws IOException {
        Path file = write("bom.csv", "﻿ ROLLNO , Name,BRANCH,semester,CGPA,activeBacklogs,EMAIL", "R1,Asha,CSE,4,8,0,");
        assertThat(students(CsvFile.readStudents(file))).hasSize(1);
    }

    @Test
    void wrongColumnCountRejectsOnlyThatRow() throws IOException {
        List<CsvRow> rows = CsvFile.readStudents(write("cols.csv", HEADER, "R1,Asha,CSE,4,8", "R2,Bo,IT,6,7,0,"));
        assertThat(students(rows)).extracting(Student::getRollNo).containsExactly("R2");
        CsvRow bad = rejected(rows).get(0);
        assertThat(bad.lineNumber).isEqualTo(2);
        assertThat(bad.reason).isEqualTo("expected 7 columns but found 5");
        assertThat(bad.rawLine).isEqualTo("R1,Asha,CSE,4,8");
    }

    @Test
    void badNumbersAreRejectedWithClearReasons() throws IOException {
        List<CsvRow> rows = CsvFile.readStudents(write("nan.csv", HEADER,
                "R1,A,CSE,4,abc,0,", "R2,B,CSE,x,8,0,", "R3,C,CSE,4,8,1.5,", "R4,D,CSE,4,NaN,0,",
                "R5,E,CSE,4,1e999999999,0,", "R6,F,CSE,4,1e-999999999,0,", "R7,G,CSE,4,99999999999,0,"));
        assertThat(students(rows)).isEmpty();
        assertThat(rejected(rows)).extracting(r -> r.reason).containsExactly(
                "CGPA 'abc' is not a number", "semester 'x' is not a whole number",
                "activeBacklogs '1.5' is not a whole number", "CGPA 'NaN' is not a number",
                "CGPA '1e999999999' is out of range", "CGPA '1e-999999999' is out of range",
                "CGPA '99999999999' is out of range");
    }

    @Test
    void invalidValuesAreRejectedByTheStudentRules() throws IOException {
        List<CsvRow> rows = CsvFile.readStudents(write("range.csv", HEADER,
                "R1,A,CSE,4,10.01,0,", "R2,B,CSE,4,-1,0,", "R3,C,CSE,4,10.00,0,", "R4,D,CSE,4,0,-1,"));
        assertThat(students(rows)).extracting(Student::getRollNo).containsExactly("R3");
        assertThat(rejected(rows)).hasSize(3);
        assertThat(rejected(rows).get(0).reason).isEqualTo("Invalid student: CGPA must be between 0.00 and 10.00");
        assertThat(rejected(rows).get(2).reason).isEqualTo("Invalid student: Active backlogs must not be negative");
    }

    @Test
    void quotesDuplicatesBlankLinesAndWindowsLineEnds() throws IOException {
        assertThat(CsvFile.readStudents(write("quote.csv", HEADER, "R1,\"Rao, Asha\",CSE,4,8,0,")).get(0).student
                .getName()).isEqualTo("Rao, Asha");
        List<CsvRow> unclosed = CsvFile.readStudents(write("unclosed.csv", HEADER, "R1,\"Rao,CSE,4,8,0,", "R2,Bo,IT,6,7,0,"));
        assertThat(students(unclosed)).extracting(Student::getRollNo).containsExactly("R2");
        assertThat(rejected(unclosed).get(0).reason).isEqualTo("a quoted value is not closed");
        List<CsvRow> dup = CsvFile.readStudents(write("dup.csv", HEADER, "R1,Asha,CSE,4,8,0,", "r1,Other,IT,6,9,0,"));
        assertThat(students(dup)).extracting(Student::getName).containsExactly("Asha");
        assertThat(rejected(dup).get(0).lineNumber).isEqualTo(3);
        assertThat(rejected(dup).get(0).reason).isEqualTo("duplicate of 'R1' already seen on line 2");
        List<CsvRow> blank = CsvFile.readStudents(write("blank.csv", HEADER, "", "R1,A,CSE,4,8,0,", "   ", "R2,B,CSE,4,8,0,"));
        assertThat(blank).hasSize(2);
        assertThat(blank.get(1).lineNumber).isEqualTo(5);
        Path crlf = tmp.resolve("crlf.csv");
        Files.writeString(crlf, HEADER + "\r\nR1,A,CSE,4,8,0,\r\nR2,B,CSE,4,8,0,\r\n");
        assertThat(students(CsvFile.readStudents(crlf))).hasSize(2);
    }

    @Test
    @Timeout(30)
    void tenThousandRowsImportQuickly() throws IOException {
        List<String> lines = new ArrayList<>();
        lines.add(HEADER);
        Random random = new Random(3);
        for (int i = 0; i < 10_000; i++) {
            lines.add(String.format("R%05d,Student %d,CSE,%d,%d.%02d,%d,", i, i, 1 + random.nextInt(8),
                    5 + random.nextInt(5), random.nextInt(100), random.nextInt(3)));
        }
        Path file = tmp.resolve("big.csv");
        Files.write(file, lines, StandardCharsets.UTF_8);
        List<CsvRow> rows = CsvFile.readStudents(file);
        assertThat(students(rows)).hasSize(10_000);
        assertThat(rejected(rows)).isEmpty();
    }

    @Test
    void exportThenReimportGivesTheSameStudents() {
        List<Student> original = List.of(
                new Student("R1", "Rao, Asha", "CSE", 4, new BigDecimal("8.50"), 0, "asha@uni.edu"),
                new Student("R2", "Quote \"Q\" Bo", "IT", 6, new BigDecimal("7.25"), 2, null),
                new Student("R3", "Plain", "ECE", 8, new BigDecimal("10.00"), 0, null),
                new Student("R4", "Zero", "ME", 1, new BigDecimal("0.00"), 7, "z@z.io"));
        Path file = tmp.resolve("export.csv");
        CsvFile.writeStudents(file, original);
        List<Student> back = students(CsvFile.readStudents(file));
        assertThat(back).hasSize(4);
        for (int i = 0; i < 4; i++) {
            Student a = original.get(i);
            Student b = back.get(i);
            assertThat(b.getRollNo()).isEqualTo(a.getRollNo());
            assertThat(b.getName()).isEqualTo(a.getName());
            assertThat(b.getBranch()).isEqualTo(a.getBranch());
            assertThat(b.getSemester()).isEqualTo(a.getSemester());
            assertThat(b.getCgpa()).isEqualTo(a.getCgpa());
            assertThat(b.getActiveBacklogs()).isEqualTo(a.getActiveBacklogs());
            assertThat(b.getEmail()).isEqualTo(a.getEmail());
        }
    }

    @Test
    void companyRowsParseBranchListsAndRejectBadRows() throws IOException {
        String header = "name,minCgpa,maxBacklogs,allowedBranches,packageLpa,seats";
        List<CsvRow> good = CsvFile.readCompanies(write("companies.csv", header, "Acme,7.5,1,CSE|it,12.5,3", "Open,6,0,,4,10"));
        assertThat(good.get(0).company.getAllowedBranches()).containsExactly("CSE", "IT");
        assertThat(good.get(0).company.getMinCgpa()).isEqualTo(new BigDecimal("7.50"));
        assertThat(good.get(1).company.getAllowedBranches()).isEmpty();
        List<CsvRow> rows = CsvFile.readCompanies(write("badcompanies.csv", header,
                "A,11,0,,4,10", "B,7,0,,4,0", "C,7,x,,4,1", "D,7,0,,four,1", "E,7,0,,4", "F,7,0,,4,1", "f,8,0,,5,2"));
        assertThat(rows.get(5).company.getName()).isEqualTo("F");
        assertThat(rejected(rows)).extracting(r -> r.reason).containsExactly(
                "Invalid company: Minimum CGPA must be between 0.00 and 10.00",
                "Invalid company: Seats must be greater than zero",
                "maxBacklogs 'x' is not a whole number",
                "package 'four' is not a number",
                "expected 6 columns but found 5",
                "duplicate of 'f' already seen on line 7");
    }

    @Test
    void companyExportThenReimportKeepsEverythingExceptTheId() {
        List<Company> original = List.of(company(1, "Acme, Inc", "7.50", 1, 3, "CSE", "IT"), company(2, "Open", "6.00", 0, 5));
        Path file = tmp.resolve("companies-out.csv");
        CsvFile.writeCompanies(file, original);
        List<CsvRow> back = CsvFile.readCompanies(file);
        assertThat(back).hasSize(2);
        for (int i = 0; i < 2; i++) {
            Company a = original.get(i);
            Company b = back.get(i).company;
            assertThat(b.getId()).isZero();
            assertThat(b.getName()).isEqualTo(a.getName());
            assertThat(b.getMinCgpa()).isEqualTo(a.getMinCgpa());
            assertThat(b.getMaxBacklogs()).isEqualTo(a.getMaxBacklogs());
            assertThat(b.getAllowedBranches()).isEqualTo(a.getAllowedBranches());
            assertThat(b.getPackageLpa()).isEqualTo(a.getPackageLpa());
            assertThat(b.getSeats()).isEqualTo(a.getSeats());
        }
    }

    @Test
    void rejectsFileIsValidCsvThatKeepsTheOriginalRow() throws IOException {
        Path rejects = tmp.resolve("rejects.csv");
        CsvRow row = new CsvRow(7, "R1,\"Rao, A\",x");
        row.reason = "bad, very bad";
        CsvFile.writeRejects(rejects, List.of(row));
        List<String> lines = Files.readAllLines(rejects);
        assertThat(lines.get(0)).isEqualTo("line,reason,row");
        assertThat(CsvFile.parseLine(lines.get(1))).containsExactly("7", "bad, very bad", "R1,\"Rao, A\",x");
    }

    @Test
    void writingToAnUnwritableLocationFailsWithAReadableException() throws IOException {
        Path blocker = tmp.resolve("afile");
        Files.writeString(blocker, "x");
        assertThatThrownBy(() -> CsvFile.write(blocker.resolve("sub").resolve("x.csv"), List.of("a"), List.of()))
                .isInstanceOf(PlaceWiseException.class).hasMessageContaining("Cannot write");
    }
}

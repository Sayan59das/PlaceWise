package com.placewise;

import java.io.BufferedWriter;
import java.io.FileWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A table with a title, column headings and rows of text. It can be shown as aligned text,
 * written as CSV, or saved to a file. The static methods build the placement reports.
 */
public class Report {

    private static final List<String> STUDENT_COLUMNS = List.of("Roll No", "Name", "Branch", "Semester", "CGPA", "Backlogs");
    private static final List<String> SCREEN_COLUMNS = List.of("Roll No", "Name", "Branch", "Sem", "CGPA", "Backlogs", "Email");

    private final String title;
    private final List<String> headers;
    private final List<List<String>> rows;

    public Report(String title, List<String> headers, List<List<String>> rows) {
        this.title = title;
        this.headers = headers;
        this.rows = rows;
    }

    public String getTitle() {
        return title;
    }

    public List<String> getHeaders() {
        return headers;
    }

    public List<List<String>> getRows() {
        return rows;
    }

    // ------------------------------------------------------------------ text and CSV

    /** Every column is padded to the width of its longest cell. */
    public String toText() {
        int[] widths = new int[headers.size()];
        for (int c = 0; c < widths.length; c++) {
            widths[c] = headers.get(c).length();
        }
        for (List<String> row : rows) {
            for (int c = 0; c < widths.length; c++) {
                widths[c] = Math.max(widths[c], row.get(c).length());
            }
        }
        StringBuilder out = new StringBuilder();
        out.append(title).append('\n');
        out.append("=".repeat(Math.max(title.length(), 1))).append("\n\n");
        appendRow(out, headers, widths);
        StringBuilder rule = new StringBuilder();
        for (int c = 0; c < widths.length; c++) {
            if (c > 0) {
                rule.append("  ");
            }
            rule.append("-".repeat(widths[c]));
        }
        out.append(rule).append('\n');
        for (List<String> row : rows) {
            appendRow(out, row, widths);
        }
        out.append('\n').append(rows.size());
        if (rows.size() == 1) {
            out.append(" row\n");
        } else {
            out.append(" rows\n");
        }
        return out.toString();
    }

    private static void appendRow(StringBuilder out, List<String> cells, int[] widths) {
        StringBuilder line = new StringBuilder();
        for (int c = 0; c < widths.length; c++) {
            if (c > 0) {
                line.append("  ");
            }
            line.append(String.format("%-" + widths[c] + "s", cells.get(c)));
        }
        out.append(line.toString().stripTrailing()).append('\n');
    }

    public String toCsv() {
        StringBuilder out = new StringBuilder();
        out.append(CsvFile.formatLine(headers)).append('\n');
        for (List<String> row : rows) {
            out.append(CsvFile.formatLine(row)).append('\n');
        }
        return out.toString();
    }

    /** Saves the report as baseName.txt or baseName.csv in the directory and returns the file. */
    public Path write(Path directory, String baseName, boolean csv) {
        String extension = ".txt";
        String text;
        if (csv) {
            extension = ".csv";
            text = toCsv();
        } else {
            text = toText();
        }
        Path file = directory.resolve(safeName(baseName) + extension);
        try {
            Files.createDirectories(directory);
            try (BufferedWriter writer = new BufferedWriter(new FileWriter(file.toFile(), StandardCharsets.UTF_8))) {
                writer.write(text);
            }
        } catch (IOException e) {
            throw new PlaceWiseException("Cannot write the report " + file + ": " + e.getMessage(), e);
        }
        return file;
    }

    /** Only letters, digits, dot, dash and underscore, so a name like ../../evil stays inside the folder. */
    static String safeName(String name) {
        String cleaned = name.trim().replaceAll("[^A-Za-z0-9._-]", "_");
        if (cleaned.isEmpty() || cleaned.replace(".", "").isEmpty()) {
            return "report";
        }
        return cleaned;
    }

    // ------------------------------------------------------------------ the placement reports

    public static Report eligibleList(Company company, List<Student> eligible) {
        List<Student> sorted = new ArrayList<>(eligible);
        SortField.ROLL_NO.sort(sorted);
        List<List<String>> rows = new ArrayList<>();
        for (Student student : sorted) {
            rows.add(reportCells(student));
        }
        return new Report("Eligible students - " + company.getName(), STUDENT_COLUMNS, rows);
    }

    public static Report rankedList(Company company, List<Student> ranked) {
        List<String> headers = new ArrayList<>();
        headers.add("Rank");
        headers.addAll(STUDENT_COLUMNS);
        List<List<String>> rows = new ArrayList<>();
        for (int i = 0; i < ranked.size(); i++) {
            List<String> cells = new ArrayList<>();
            cells.add(String.valueOf(i + 1));
            cells.addAll(reportCells(ranked.get(i)));
            rows.add(cells);
        }
        return new Report("Ranked eligible students - " + company.getName(), headers, rows);
    }

    public static Report branchSummary(List<BranchSummary> summaries) {
        List<List<String>> rows = new ArrayList<>();
        for (BranchSummary s : summaries) {
            rows.add(List.of(s.branch, String.valueOf(s.count), s.averageCgpa.toPlainString(),
                    s.highestCgpa.toPlainString()));
        }
        return new Report("Branch-wise summary", List.of("Branch", "Students", "Average CGPA", "Highest CGPA"), rows);
    }

    public static Report overallSummary(PlacementSummary summary) {
        List<List<String>> rows = new ArrayList<>();
        for (Map.Entry<String, String> entry : summary.toRows().entrySet()) {
            rows.add(List.of(entry.getKey(), entry.getValue()));
        }
        return new Report("Overall placement summary", List.of("Metric", "Value"), rows);
    }

    private static List<String> reportCells(Student s) {
        return List.of(s.getRollNo(), s.getName(), s.getBranch(), String.valueOf(s.getSemester()),
                s.getCgpa().toPlainString(), String.valueOf(s.getActiveBacklogs()));
    }

    // ------------------------------------------------------------------ tables for the terminal screens

    public static String studentTable(String title, List<Student> students) {
        List<List<String>> rows = new ArrayList<>();
        for (Student student : students) {
            rows.add(screenCells(student));
        }
        return new Report(title, SCREEN_COLUMNS, rows).toText();
    }

    /** firstRank is the rank of the first student in the list (page 2 of 10 starts at 11). */
    public static String rankedTable(String title, List<Student> ranked, int firstRank) {
        List<String> headers = new ArrayList<>();
        headers.add("Rank");
        headers.addAll(SCREEN_COLUMNS);
        List<List<String>> rows = new ArrayList<>();
        for (int i = 0; i < ranked.size(); i++) {
            List<String> cells = new ArrayList<>();
            cells.add(String.valueOf(firstRank + i));
            cells.addAll(screenCells(ranked.get(i)));
            rows.add(cells);
        }
        return new Report(title, headers, rows).toText();
    }

    public static String companyTable(List<Company> companies) {
        List<List<String>> rows = new ArrayList<>();
        for (Company c : companies) {
            rows.add(List.of(String.valueOf(c.getId()), c.getName(), c.getMinCgpa().toPlainString(),
                    String.valueOf(c.getMaxBacklogs()), c.branchesLabel(), c.getPackageLpa().toPlainString(),
                    String.valueOf(c.getSeats())));
        }
        return new Report("Companies",
                List.of("Id", "Name", "Min CGPA", "Max backlogs", "Branches", "Package LPA", "Seats"), rows).toText();
    }

    private static List<String> screenCells(Student s) {
        return List.of(s.getRollNo(), s.getName(), s.getBranch(), String.valueOf(s.getSemester()),
                s.getCgpa().toPlainString(), String.valueOf(s.getActiveBacklogs()), s.getEmailOrBlank());
    }
}

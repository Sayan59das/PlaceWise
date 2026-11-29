package com.placewise;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Reading and writing CSV files of students and companies.
 *
 * A problem with the WHOLE file (missing, a folder, empty, wrong header) throws one PlaceWiseException.
 * A problem with ONE row never stops the import: the row is marked with its reason and reading goes on.
 */
public class CsvFile {

    public static final List<String> STUDENT_HEADER =
            List.of("rollNo", "name", "branch", "semester", "cgpa", "activeBacklogs", "email");
    public static final List<String> COMPANY_HEADER =
            List.of("name", "minCgpa", "maxBacklogs", "allowedBranches", "packageLpa", "seats");

    // ------------------------------------------------------------------ one line of text <-> fields

    /**
     * Splits one line into fields. A comma ends a field unless it is inside quotes; two quotes inside
     * quotes mean one real quote. It walks the line one character at a time, remembering two things:
     * are we inside quotes, and are we at the start of a field.
     */
    public static List<String> parseLine(String line) {
        List<String> fields = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;
        boolean atFieldStart = true;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (inQuotes) {
                if (ch != '"') {
                    current.append(ch);
                } else if (i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    current.append('"'); // doubled quote = one literal quote
                    i++;
                } else {
                    inQuotes = false;
                }
            } else if (ch == '"' && atFieldStart) {
                inQuotes = true;
                atFieldStart = false;
            } else if (ch == ',') {
                fields.add(current.toString());
                current.setLength(0);
                atFieldStart = true;
            } else {
                current.append(ch);
                atFieldStart = false;
            }
        }
        if (inQuotes) {
            throw new IllegalArgumentException("a quoted value is not closed");
        }
        fields.add(current.toString());
        return fields;
    }

    /** Joins fields into one line, adding quotes where a value needs them. */
    public static String formatLine(List<String> fields) {
        StringBuilder line = new StringBuilder();
        for (int i = 0; i < fields.size(); i++) {
            if (i > 0) {
                line.append(',');
            }
            line.append(escape(fields.get(i)));
        }
        return line.toString();
    }

    public static String escape(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        boolean needsQuotes = value.indexOf(',') >= 0 || value.indexOf('"') >= 0
                || value.indexOf('\n') >= 0 || value.indexOf('\r') >= 0
                || !value.equals(value.strip());
        if (needsQuotes) {
            return '"' + value.replace("\"", "\"\"") + '"';
        }
        return value;
    }

    // ------------------------------------------------------------------ reading

    /** Reads a students file. Rows with the same roll number as an earlier row are refused. */
    public static List<CsvRow> readStudents(Path file) {
        List<CsvRow> rows = readRows(file, STUDENT_HEADER);
        Map<String, Integer> firstLineOfRoll = new HashMap<>();
        for (CsvRow row : rows) {
            try {
                Student student = toStudent(parseLine(row.rawLine));
                String key = student.getRollNo();
                if (firstLineOfRoll.containsKey(key)) {
                    row.reason = "duplicate of '" + key + "' already seen on line " + firstLineOfRoll.get(key);
                } else {
                    firstLineOfRoll.put(key, row.lineNumber);
                    row.student = student;
                }
            } catch (IllegalArgumentException | ArithmeticException | PlaceWiseException e) { // multi-catch
                row.reason = String.valueOf(e.getMessage());
            }
        }
        return rows;
    }

    /** Reads a companies file. Rows with the same name (ignoring capitals) as an earlier row are refused. */
    public static List<CsvRow> readCompanies(Path file) {
        List<CsvRow> rows = readRows(file, COMPANY_HEADER);
        Map<String, Integer> firstLineOfName = new HashMap<>();
        for (CsvRow row : rows) {
            try {
                Company company = toCompany(parseLine(row.rawLine));
                String key = company.getName().toLowerCase(Locale.ROOT);
                if (firstLineOfName.containsKey(key)) {
                    row.reason = "duplicate of '" + key + "' already seen on line " + firstLineOfName.get(key);
                } else {
                    firstLineOfName.put(key, row.lineNumber);
                    row.company = company;
                }
            } catch (IllegalArgumentException | ArithmeticException | PlaceWiseException e) {
                row.reason = String.valueOf(e.getMessage());
            }
        }
        return rows;
    }

    /** Checks the file and its header, then returns every non-blank line after the header. */
    private static List<CsvRow> readRows(Path file, List<String> header) {
        if (!Files.exists(file)) {
            throw new PlaceWiseException("File not found: " + file);
        }
        if (Files.isDirectory(file)) {
            throw new PlaceWiseException("That is a folder, not a CSV file: " + file);
        }
        try (BufferedReader reader = new BufferedReader(new FileReader(file.toFile(), StandardCharsets.UTF_8))) {
            String headerLine = reader.readLine();
            if (headerLine == null) {
                throw new PlaceWiseException("The file is empty (no header line): " + file);
            }
            checkHeader(headerLine, header);
            List<CsvRow> rows = new ArrayList<>();
            int lineNumber = 1; // line 1 was the header
            String line = reader.readLine();
            while (line != null) {
                lineNumber++;
                if (!line.isBlank()) {
                    rows.add(new CsvRow(lineNumber, line));
                }
                line = reader.readLine();
            }
            return rows;
        } catch (IOException e) {
            throw new PlaceWiseException("Could not read " + file + ": " + e.getMessage(), e);
        }
    }

    /** The header must name the expected columns, in order; capitals and spaces do not matter. */
    private static void checkHeader(String headerLine, List<String> expected) {
        String line = headerLine;
        if (line.startsWith("﻿")) { // Excel puts an invisible "byte order mark" at the start
            line = line.substring(1);
        }
        List<String> actual;
        try {
            actual = parseLine(line);
        } catch (IllegalArgumentException e) {
            throw new PlaceWiseException("The header line is not valid CSV: " + e.getMessage());
        }
        boolean matches = actual.size() == expected.size();
        for (int i = 0; matches && i < actual.size(); i++) {
            String found = actual.get(i).trim().toLowerCase(Locale.ROOT);
            if (!found.equals(expected.get(i).toLowerCase(Locale.ROOT))) {
                matches = false;
            }
        }
        if (!matches) {
            throw new PlaceWiseException("Unexpected header. Expected: " + String.join(",", expected)
                    + " but found: " + headerLine.trim());
        }
    }

    private static Student toStudent(List<String> fields) {
        if (fields.size() != STUDENT_HEADER.size()) {
            throw new IllegalArgumentException("expected " + STUDENT_HEADER.size() + " columns but found " + fields.size());
        }
        Student student = new Student(fields.get(0), fields.get(1), fields.get(2),
                parseInt(fields.get(3), "semester"), parseCgpa(fields.get(4)),
                parseInt(fields.get(5), "activeBacklogs"), fields.get(6));
        student.checkValid();
        return student;
    }

    private static Company toCompany(List<String> fields) {
        if (fields.size() != COMPANY_HEADER.size()) {
            throw new IllegalArgumentException("expected " + COMPANY_HEADER.size() + " columns but found " + fields.size());
        }
        Set<String> branches = new HashSet<>();
        if (!fields.get(3).isBlank()) {
            for (String branch : fields.get(3).split("\\|")) {
                branches.add(branch);
            }
        }
        Company company = new Company(0, fields.get(0), parseCgpa(fields.get(1)),
                parseInt(fields.get(2), "maxBacklogs"), branches, parseMoney(fields.get(4)),
                parseInt(fields.get(5), "seats"));
        company.checkValid();
        return company;
    }

    /** Also refuses absurd numbers such as 1e999999999 before they can ask for huge amounts of memory. */
    private static BigDecimal parseCgpa(String text) {
        BigDecimal value;
        try {
            value = new BigDecimal(text.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("CGPA '" + text.trim() + "' is not a number");
        }
        if (value.precision() - value.scale() > 6 || value.scale() > 20) {
            throw new IllegalArgumentException("CGPA '" + text.trim() + "' is out of range");
        }
        return value;
    }

    private static BigDecimal parseMoney(String text) {
        BigDecimal value;
        try {
            value = new BigDecimal(text.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("package '" + text.trim() + "' is not a number");
        }
        if (value.precision() - value.scale() > 8 || value.scale() > 20) {
            throw new IllegalArgumentException("package '" + text.trim() + "' is out of range");
        }
        return value;
    }

    private static int parseInt(String text, String column) {
        try {
            return Integer.parseInt(text.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(column + " '" + text.trim() + "' is not a whole number");
        }
    }

    // ------------------------------------------------------------------ writing

    /** Writes a header line and the rows (character streams: FileWriter inside a BufferedWriter). */
    public static void write(Path file, List<String> header, List<List<String>> rows) {
        try {
            Path parent = file.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            try (BufferedWriter writer = new BufferedWriter(new FileWriter(file.toFile(), StandardCharsets.UTF_8))) {
                writer.write(formatLine(header));
                writer.newLine();
                for (List<String> row : rows) {
                    writer.write(formatLine(row));
                    writer.newLine();
                }
            }
        } catch (IOException e) {
            throw new PlaceWiseException("Cannot write " + file + ": " + e.getMessage(), e);
        }
    }

    public static void writeStudents(Path file, List<Student> students) {
        List<List<String>> rows = new ArrayList<>();
        for (Student s : students) {
            rows.add(List.of(s.getRollNo(), s.getName(), s.getBranch(), String.valueOf(s.getSemester()),
                    s.getCgpa().toPlainString(), String.valueOf(s.getActiveBacklogs()), s.getEmailOrBlank()));
        }
        write(file, STUDENT_HEADER, rows);
    }

    public static void writeCompanies(Path file, List<Company> companies) {
        List<List<String>> rows = new ArrayList<>();
        for (Company c : companies) {
            rows.add(List.of(c.getName(), c.getMinCgpa().toPlainString(), String.valueOf(c.getMaxBacklogs()),
                    String.join("|", c.getAllowedBranches()), c.getPackageLpa().toPlainString(),
                    String.valueOf(c.getSeats())));
        }
        write(file, COMPANY_HEADER, rows);
    }

    /** rejects.csv: line number, reason and the original text of every refused row. */
    public static void writeRejects(Path file, List<CsvRow> rejected) {
        List<List<String>> rows = new ArrayList<>();
        for (CsvRow row : rejected) {
            rows.add(List.of(String.valueOf(row.lineNumber), row.reason, row.rawLine));
        }
        write(file, List.of("line", "reason", "row"), rows);
    }
}

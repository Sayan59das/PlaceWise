package com.placewise;

/**
 * One data row of a CSV file being imported: its line number and text, and either the student or
 * company it holds, or the reason it was refused. A simple holder of values.
 */
public class CsvRow {

    public final int lineNumber;
    public final String rawLine;
    public Student student;   // set when a students file row was good
    public Company company;   // set when a companies file row was good
    public String reason;     // set when the row was refused

    public CsvRow(int lineNumber, String rawLine) {
        this.lineNumber = lineNumber;
        this.rawLine = rawLine;
    }

    public boolean isRejected() {
        return reason != null;
    }
}

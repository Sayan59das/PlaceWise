package com.placewise;

import java.nio.file.Path;

/** The outcome of one CSV import. A simple holder of values. */
public class ImportSummary {

    public final int dataRows;
    public final int imported;
    public final int rejected;
    public final Path rejectsFile; // null when nothing was refused (then no file is written)

    public ImportSummary(int dataRows, int imported, int rejected, Path rejectsFile) {
        this.dataRows = dataRows;
        this.imported = imported;
        this.rejected = rejected;
        this.rejectsFile = rejectsFile;
    }

    /** For example "Imported 3 of 13 rows; 10 rejected (see placewise-data/rejects.csv)". */
    public String describe() {
        String text = "Imported " + imported + " of " + dataRows + " rows; " + rejected + " rejected";
        if (rejectsFile == null) {
            return text;
        }
        return text + " (see " + rejectsFile + ")";
    }
}

package com.placewise;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/** Terminal screen 8: the reports, exports and the audit-log backup. */
public class ReportMenu {

    private final ConsoleInput in;
    private final PlacementManager manager;

    public ReportMenu(ConsoleInput in, PlacementManager manager) {
        this.in = in;
        this.manager = manager;
    }

    public void run() {
        int choice = -1;
        while (choice != 0) {
            choice = in.choose("Reports and export", List.of("Eligible list of a company",
                    "Ranked list of a company", "Branch-wise summary", "Overall placement summary",
                    "Export EVERY report (text and CSV)", "Export all students as CSV",
                    "Export all companies as CSV", "Back up the audit log"));
            if (choice == 1) {
                single(manager.eligibleReport(MainMenu.pickCompany(in, manager).getId()));
            } else if (choice == 2) {
                single(manager.rankedReport(MainMenu.pickCompany(in, manager).getId()));
            } else if (choice == 3) {
                single(manager.branchReport());
            } else if (choice == 4) {
                single(manager.overallReport());
            } else if (choice == 5) {
                List<Path> files = manager.exportAllReports(reportFolder());
                in.println("Wrote " + files.size() + " files:");
                for (Path file : files) {
                    in.println("  " + file);
                }
            } else if (choice == 6) {
                Path file = in.path("Target CSV file", manager.getDataDir().resolve("students-export.csv"));
                in.println("Wrote " + manager.exportStudents(file) + " students to " + file);
            } else if (choice == 7) {
                Path file = in.path("Target CSV file", manager.getDataDir().resolve("companies-export.csv"));
                in.println("Wrote " + manager.exportCompanies(file) + " companies to " + file);
            } else if (choice == 8) {
                in.println("Audit log copied to " + manager.backupAudit());
            }
        }
    }

    private Path reportFolder() {
        return in.path("Folder for the report", manager.getDataDir().resolve("reports"));
    }

    /** Shows one report, then offers to save it as a text or CSV file. */
    private void single(Report report) {
        in.println(report.toText());
        int format = in.integer("Export as 1 = text file, 2 = CSV file, 0 = just show", 0, 2, 0);
        if (format == 0) {
            return;
        }
        String baseName = report.getTitle().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-");
        Path file = report.write(reportFolder(), baseName, format == 2);
        in.println("Wrote " + file);
    }
}

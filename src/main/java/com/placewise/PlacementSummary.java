package com.placewise;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;

/** The overall placement numbers. A simple holder of values. */
public class PlacementSummary {

    public int totalStudents;
    public int totalCompanies;
    public int totalSeats;
    public int eligibleForAny;           // students eligible for at least one company
    public int eligibleForNone;
    public BigDecimal avgEligibleCompanies;
    public int applications;
    public int selected;
    public int waitlisted;
    public int rejected;
    public int withdrawn;
    public int placedStudents;           // students with at least one seat
    public BigDecimal placementPercent;

    /** The rows of the "Overall placement summary" report, in order (LinkedHashMap keeps the order). */
    public Map<String, String> toRows() {
        Map<String, String> rows = new LinkedHashMap<>();
        rows.put("Total students", String.valueOf(totalStudents));
        rows.put("Total companies", String.valueOf(totalCompanies));
        rows.put("Total seats", String.valueOf(totalSeats));
        rows.put("Students eligible for at least one company", String.valueOf(eligibleForAny));
        rows.put("Students eligible for no company", String.valueOf(eligibleForNone));
        rows.put("Average companies per student", avgEligibleCompanies.toPlainString());
        rows.put("Applications recorded", String.valueOf(applications));
        rows.put("Selected", String.valueOf(selected));
        rows.put("Waitlisted", String.valueOf(waitlisted));
        rows.put("Rejected", String.valueOf(rejected));
        rows.put("Withdrawn", String.valueOf(withdrawn));
        rows.put("Students placed", String.valueOf(placedStudents));
        rows.put("Placement percentage", placementPercent.toPlainString() + "%");
        return rows;
    }
}

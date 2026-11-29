package com.placewise;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * One student. A student never changes after it is made: to "change" one, make a new Student.
 * That makes students safe to share between threads.
 *
 * The natural order (compareTo) is the RANKING order: higher CGPA first, then fewer backlogs,
 * then name, then roll number. So Collections.sort(list) ranks a list of students.
 */
public class Student implements Comparable<Student> {

    public static final BigDecimal MIN_CGPA = new BigDecimal("0.00");
    public static final BigDecimal MAX_CGPA = new BigDecimal("10.00");

    private final String rollNo;
    private final String name;
    private final String branch;
    private final int semester;
    private final BigDecimal cgpa;
    private final int activeBacklogs;
    private final String email; // null when the student has no email

    public Student(String rollNo, String name, String branch, int semester, BigDecimal cgpa,
                   int activeBacklogs, String email) {
        this.rollNo = normalizeRoll(rollNo);
        this.name = clean(name);
        this.branch = clean(branch).toUpperCase(Locale.ROOT);
        this.semester = semester;
        this.cgpa = twoDecimals(cgpa);
        this.activeBacklogs = activeBacklogs;
        String trimmedEmail = clean(email);
        if (trimmedEmail.isEmpty()) {
            this.email = null;
        } else {
            this.email = trimmedEmail;
        }
    }

    /** Roll numbers are compared without spaces and without caring about capital letters. */
    public static String normalizeRoll(String rollNo) {
        return clean(rollNo).toUpperCase(Locale.ROOT);
    }

    /** CGPA always has exactly two decimals, so 7.5 becomes 7.50 and 7.555 becomes 7.56. */
    public static BigDecimal twoDecimals(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    private static String clean(String text) {
        if (text == null) {
            return "";
        }
        return text.trim();
    }

    public String getRollNo() {
        return rollNo;
    }

    public String getName() {
        return name;
    }

    public String getBranch() {
        return branch;
    }

    public int getSemester() {
        return semester;
    }

    public BigDecimal getCgpa() {
        return cgpa;
    }

    public int getActiveBacklogs() {
        return activeBacklogs;
    }

    public String getEmail() {
        return email;
    }

    /** The email, or "" when there is none. */
    public String getEmailOrBlank() {
        if (email == null) {
            return "";
        }
        return email;
    }

    /** Every rule this student breaks. An empty list means the student is valid. */
    public List<String> problems() {
        List<String> problems = new ArrayList<>();
        if (rollNo.isBlank()) {
            problems.add("Roll number must not be blank");
        }
        if (name.isBlank()) {
            problems.add("Name must not be blank");
        }
        if (branch.isBlank()) {
            problems.add("Branch must not be blank");
        }
        if (!isBetween(semester, 1, 8)) {
            problems.add("Semester must be between 1 and 8");
        }
        if (!isBetween(cgpa, MIN_CGPA, MAX_CGPA)) {
            problems.add("CGPA must be between 0.00 and 10.00");
        }
        if (activeBacklogs < 0) {
            problems.add("Active backlogs must not be negative");
        }
        if (email != null && !email.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) {
            problems.add("Email address is not valid");
        }
        return problems;
    }

    /** Throws a PlaceWiseException listing every problem, if there is any. */
    public void checkValid() {
        List<String> problems = problems();
        if (!problems.isEmpty()) {
            throw new PlaceWiseException("Invalid student: " + String.join("; ", problems), problems);
        }
    }

    /** A generic method: works for any type that can be compared, here Integer and BigDecimal. */
    public static <V extends Comparable<V>> boolean isBetween(V value, V min, V max) {
        return value.compareTo(min) >= 0 && value.compareTo(max) <= 0;
    }

    /** The ranking order. A negative result means "this student ranks higher than other". */
    @Override
    public int compareTo(Student other) {
        int byCgpa = other.cgpa.compareTo(this.cgpa); // other before this: higher CGPA comes first
        if (byCgpa != 0) {
            return byCgpa;
        }
        int byBacklogs = Integer.compare(this.activeBacklogs, other.activeBacklogs); // fewer first
        if (byBacklogs != 0) {
            return byBacklogs;
        }
        int byName = this.name.compareToIgnoreCase(other.name);
        if (byName != 0) {
            return byName;
        }
        return this.rollNo.compareTo(other.rollNo); // roll numbers are unique, so there is never a tie
    }
}

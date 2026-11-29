package com.placewise;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** The fields a list of students can be sorted by. Ties are always broken by roll number. */
public enum SortField {
    ROLL_NO, NAME, BRANCH, SEMESTER, CGPA, BACKLOGS;

    /** Sorts the list in place by this field. */
    public void sort(List<Student> students) {
        students.sort(new FieldOrder(this));
    }

    /** "cgpa", "Roll No" and "ROLL_NO" all work. Returns null for an unknown name. */
    public static SortField parse(String text) {
        if (text == null) {
            return null;
        }
        String wanted = text.trim().toUpperCase(Locale.ROOT).replace(' ', '_');
        for (SortField field : values()) {
            if (field.name().equals(wanted)) {
                return field;
            }
        }
        return null;
    }

    /** Compares two students by one field. */
    private static class FieldOrder implements Comparator<Student> {

        private final SortField field;

        FieldOrder(SortField field) {
            this.field = field;
        }

        @Override
        public int compare(Student a, Student b) {
            int result = 0; // ROLL_NO adds nothing here: the tie-break below decides
            if (field == NAME) {
                result = a.getName().compareToIgnoreCase(b.getName());
            } else if (field == BRANCH) {
                result = a.getBranch().compareTo(b.getBranch());
            } else if (field == SEMESTER) {
                result = Integer.compare(a.getSemester(), b.getSemester());
            } else if (field == CGPA) {
                result = b.getCgpa().compareTo(a.getCgpa()); // highest CGPA first
            } else if (field == BACKLOGS) {
                result = Integer.compare(a.getActiveBacklogs(), b.getActiveBacklogs());
            }
            if (result != 0) {
                return result;
            }
            return a.getRollNo().compareTo(b.getRollNo());
        }
    }
}

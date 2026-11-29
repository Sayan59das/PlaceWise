package com.placewise;

import java.util.ArrayList;
import java.util.List;

/**
 * The one error type of PlaceWise. The message is written for the user.
 * When a student or company is invalid, the exception also carries the list of every problem found.
 */
public class PlaceWiseException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final ArrayList<String> problems = new ArrayList<>();

    public PlaceWiseException(String message) {
        super(message);
    }

    public PlaceWiseException(String message, Throwable cause) {
        super(message, cause);
    }

    public PlaceWiseException(String message, List<String> problems) {
        super(message);
        this.problems.addAll(problems);
    }

    public List<String> getProblems() {
        return new ArrayList<>(problems);
    }
}

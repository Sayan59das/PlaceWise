package com.placewise;

import java.math.BigDecimal;
import java.util.Set;

/** Small helpers that make test students, companies and waits short to write. */
public final class TestData {

    private static final long TIMEOUT_NANOS = 10_000_000_000L;

    private TestData() {
    }

    public static Student student(String roll, String name, String branch, String cgpa, int backlogs) {
        return new Student(roll, name, branch, 6, new BigDecimal(cgpa), backlogs, null);
    }

    public static Student student(String roll, String cgpa, int backlogs) {
        return student(roll, "Student " + roll, "CSE", cgpa, backlogs);
    }

    public static Company company(String name, String minCgpa, int maxBacklogs, int seats, String... branches) {
        return company(0, name, minCgpa, maxBacklogs, seats, branches);
    }

    public static Company company(long id, String name, String minCgpa, int maxBacklogs, int seats,
                                  String... branches) {
        return new Company(id, name, new BigDecimal(minCgpa), maxBacklogs, Set.of(branches), new BigDecimal("10"),
                seats);
    }

    /** Waits (at most 10 seconds) until the thread is in the wanted state. */
    public static void awaitState(Thread thread, Thread.State wanted) {
        long deadline = System.nanoTime() + TIMEOUT_NANOS;
        while (thread.getState() != wanted) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("Timed out waiting for thread " + thread.getName() + " to be " + wanted
                        + " (was " + thread.getState() + ")");
            }
            sleepOneMillisecond();
        }
    }

    /** Waits (at most 10 seconds) until the thread has finished. */
    public static void awaitFinished(Thread thread) {
        try {
            thread.join(10_000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AssertionError("Interrupted while joining " + thread.getName(), e);
        }
        if (thread.isAlive()) {
            throw new AssertionError("Thread " + thread.getName() + " did not finish; state " + thread.getState());
        }
    }

    static void sleepOneMillisecond() {
        try {
            Thread.sleep(1);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AssertionError("Interrupted while waiting", e);
        }
    }
}

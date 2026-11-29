package com.placewise;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Shows a race condition and its cure. The same threads do the same job twice: once against the
 * unsafe allocator, once against the safe one. The unsafe run gives out seats that do not exist.
 */
public class RaceDemo {

    public static final int DEFAULT_THREADS = 8;
    public static final int DEFAULT_COMPANIES = 3;
    public static final int DEFAULT_SEATS = 2;
    public static final int DEFAULT_ATTEMPTS = 20;
    public static final int DEFAULT_WINDOW_MILLIS = 5;
    public static final long DEFAULT_SEED = 7;

    private final int threads;
    private final int companies;
    private final int seatsPerCompany;
    private final int attemptsPerThread;
    private final int windowMillis;
    private final long seed;

    // the results of the last run()
    private int unsafeGranted;
    private int unsafeOversold;
    private int safeGranted;
    private int safeOversold;

    public RaceDemo(int threads, int companies, int seatsPerCompany, int attemptsPerThread, int windowMillis,
                    long seed) {
        if (threads < 2 || threads > 64) {
            throw new IllegalArgumentException("threads must be between 2 and 64");
        }
        if (companies < 1 || companies > 20) {
            throw new IllegalArgumentException("companies must be between 1 and 20");
        }
        if (seatsPerCompany < 1 || seatsPerCompany > 10_000) {
            throw new IllegalArgumentException("seats must be between 1 and 10000");
        }
        if (attemptsPerThread < 1) {
            throw new IllegalArgumentException("attempts must be at least 1");
        }
        if (windowMillis < 0 || windowMillis > 100) {
            throw new IllegalArgumentException("window must be between 0 and 100 ms");
        }
        this.threads = threads;
        this.companies = companies;
        this.seatsPerCompany = seatsPerCompany;
        this.attemptsPerThread = attemptsPerThread;
        this.windowMillis = windowMillis;
        this.seed = seed;
    }

    /** Runs the same workload against both allocators. */
    public void run() throws InterruptedException {
        int[] seats = new int[companies];
        for (int i = 0; i < seats.length; i++) {
            seats[i] = seatsPerCompany;
        }
        Runnable window = pause(windowMillis);
        int[] unsafe = runWorkload(new UnsafeSeatAllocator(seats, window));
        int[] safe = runWorkload(new SafeSeatAllocator(seats, window));
        unsafeGranted = sum(unsafe);
        unsafeOversold = oversold(unsafe);
        safeGranted = sum(safe);
        safeOversold = oversold(safe);
    }

    /** All racer threads start together; returns how many seats each company gave out. */
    public int[] runWorkload(SeatAllocator allocator) throws InterruptedException {
        int[][] grantedByThread = new int[threads][companies]; // each thread counts only in its own row
        StartGate gate = new StartGate();
        List<Thread> racers = new ArrayList<>();
        for (int t = 0; t < threads; t++) {
            Racer task = new Racer(allocator, t, gate, grantedByThread[t]);
            Thread racer = new Thread(task, "racer-" + (t + 1));
            racers.add(racer);
            racer.start();
        }
        try {
            gate.open();
            for (Thread racer : racers) {
                racer.join(); // after join() the main thread safely sees every racer's writes
            }
        } catch (InterruptedException e) {
            for (Thread racer : racers) {
                racer.interrupt();
            }
            throw e;
        }
        int[] granted = new int[companies];
        for (int[] row : grantedByThread) {
            for (int c = 0; c < companies; c++) {
                granted[c] += row[c];
            }
        }
        return granted;
    }

    /** One racer thread: waits for the start signal, then tries to take seats at random companies. */
    private class Racer implements Runnable {

        private final SeatAllocator allocator;
        private final int id;
        private final StartGate gate;
        private final int[] granted; // seats this racer got, per company; no other thread touches it

        Racer(SeatAllocator allocator, int id, StartGate gate, int[] granted) {
            this.allocator = allocator;
            this.id = id;
            this.gate = gate;
            this.granted = granted;
        }

        @Override
        public void run() {
            try {
                gate.awaitOpen(); // everybody starts together, so they really collide
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            Random random = new Random(seed + id);
            for (int attempt = 0; attempt < attemptsPerThread; attempt++) {
                int company = random.nextInt(companies);
                if (allocator.tryAllocate(company)) {
                    granted[company]++;
                }
            }
        }
    }

    /** The slow work between check and act: a sleep (a lambda that implements Runnable). */
    public static Runnable pause(int millis) {
        return () -> {
            if (millis <= 0) {
                Thread.yield();
                return;
            }
            try {
                Thread.sleep(millis);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        };
    }

    private static int sum(int[] values) {
        int sum = 0;
        for (int value : values) {
            sum += value;
        }
        return sum;
    }

    /** Seats given away beyond the real number. */
    private int oversold(int[] granted) {
        int oversold = 0;
        for (int seatsGranted : granted) {
            oversold += Math.max(0, seatsGranted - seatsPerCompany);
        }
        return oversold;
    }

    public int getThreads() {
        return threads;
    }

    public int getAttempts() {
        return threads * attemptsPerThread;
    }

    public int getTotalSeats() {
        return companies * seatsPerCompany;
    }

    public int getUnsafeGranted() {
        return unsafeGranted;
    }

    public int getUnsafeOversold() {
        return unsafeOversold;
    }

    public int getSafeGranted() {
        return safeGranted;
    }

    public int getSafeOversold() {
        return safeOversold;
    }

    public List<String> lines() {
        List<String> lines = new ArrayList<>();
        lines.add("Workload: " + threads + " threads x " + attemptsPerThread + " attempts = " + getAttempts()
                + " attempts for " + getTotalSeats() + " seats (" + companies + " companies x " + seatsPerCompany + ")");
        lines.add("UNSAFE (no synchronization):  granted " + unsafeGranted + " seats -> oversold " + unsafeOversold);
        lines.add("SAFE   (lock per company):    granted " + safeGranted + " seats -> oversold " + safeOversold);
        return lines;
    }
}

package com.placewise;

import java.util.List;
import java.util.Locale;

/** Terminal screen 7: the placement drive, the race-condition demo and the thread lifecycle demo. */
public class DriveMenu {

    private static final int RACE_ATTEMPTS = 5;

    private final ConsoleInput in;
    private final PlacementManager manager;

    public DriveMenu(ConsoleInput in, PlacementManager manager) {
        this.in = in;
        this.manager = manager;
    }

    public void run() {
        int choice = -1;
        while (choice != 0) {
            choice = in.choose("Placement drive simulation", List.of("Run a drive on generated data",
                    "Run a drive on the stored students and companies", "Race-condition demo (unsafe vs safe)",
                    "Thread lifecycle demo"));
            if (choice == 1) {
                generated();
            } else if (choice == 2) {
                int recruiters = in.integer("Recruiter threads", 1, 64, PlacementDrive.DEFAULT_RECRUITERS);
                long seed = in.number("Random seed", PlacementDrive.DEFAULT_SEED);
                show(manager.runStoredDrive(recruiters, seed, in.out()));
            } else if (choice == 3) {
                race();
            } else if (choice == 4) {
                lifecycle();
            }
        }
    }

    private void generated() {
        int students = in.integer("Students", 1, 100_000, PlacementDrive.DEFAULT_STUDENTS);
        int companies = in.integer("Companies", 1, 1_000, PlacementDrive.DEFAULT_COMPANIES);
        int seats = in.integer("Seats per company", 1, 100_000, PlacementDrive.DEFAULT_SEATS);
        int recruiters = in.integer("Recruiter threads", 1, 64, PlacementDrive.DEFAULT_RECRUITERS);
        long seed = in.number("Random seed", PlacementDrive.DEFAULT_SEED);
        in.println("Starting: " + Math.min(students, 256) + " student thread(s), " + recruiters
                + " recruiter thread(s), shared queue of " + PlacementDrive.QUEUE_CAPACITY + " ...");
        show(manager.runGeneratedDrive(students, companies, seats, recruiters, seed, in.out()));
    }

    private void show(PlacementDrive drive) {
        in.blank();
        for (String line : drive.summaryLines()) {
            in.println(line);
        }
        List<String> violations = drive.checkInvariants();
        if (violations.isEmpty()) {
            in.println("Invariants: ALL HOLD (no company over its seats, nobody selected twice, every application "
                    + "has one final status, only eligible students selected, waitlist never outranks selected).");
        } else {
            in.println("INVARIANT VIOLATIONS:");
            for (String violation : violations) {
                in.println("  - " + violation);
            }
        }
        in.println(drive.getSavedNote());
    }

    private void race() {
        int threads = in.integer("Competing threads", 2, 64, RaceDemo.DEFAULT_THREADS);
        int seats = in.integer("Seats per company", 1, 10_000, RaceDemo.DEFAULT_SEATS);
        int window = in.integer("Pause between check and update, in ms", 0, 100, RaceDemo.DEFAULT_WINDOW_MILLIS);
        RaceDemo demo = new RaceDemo(threads, RaceDemo.DEFAULT_COMPANIES, seats, RaceDemo.DEFAULT_ATTEMPTS, window,
                RaceDemo.DEFAULT_SEED);
        try {
            demo.run();
            // a race is a matter of luck: if the unsafe run happened to oversell nothing, try again
            for (int attempt = 1; attempt < RACE_ATTEMPTS && demo.getUnsafeOversold() == 0; attempt++) {
                in.println("(the unsafe run was lucky this time - trying again)");
                demo.run();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new PlaceWiseException("The demo was interrupted", e);
        }
        for (String line : demo.lines()) {
            in.println(line);
        }
        if (demo.getUnsafeOversold() > 0 && demo.getSafeOversold() == 0) {
            in.println("Same workload, different result: that is a race condition, and the lock cures it.");
        } else {
            in.println("No oversell showed up this time; raise the pause or the thread count and run again.");
        }
    }

    private void lifecycle() {
        try {
            in.println("One worker thread, observed by the main thread:");
            for (Thread.State state : new ThreadLifecycleDemo().run()) {
                in.println(String.format(Locale.ROOT, "  %-14s %s", state, ThreadLifecycleDemo.explain(state)));
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new PlaceWiseException("The demo was interrupted", e);
        }
    }
}

package com.placewise;

/** THE CURE: the check and the act happen inside one synchronized block, with one lock per company. */
public class SafeSeatAllocator implements SeatAllocator {

    private final int[] remaining; // element i is only touched while holding locks[i]
    private final Object[] locks;
    private final Runnable window;

    public SafeSeatAllocator(int[] seats, Runnable window) {
        this.remaining = seats.clone();
        this.locks = new Object[seats.length];
        for (int i = 0; i < locks.length; i++) {
            locks[i] = new Object();
        }
        this.window = window;
    }

    @Override
    public boolean tryAllocate(int companyIndex) {
        synchronized (locks[companyIndex]) {
            if (remaining[companyIndex] > 0) { // CHECK ...
                window.run();
                remaining[companyIndex]--;     // ... and ACT, with nobody able to slip in between
                return true;
            }
            return false;
        }
    }

    public int seatsLeft(int companyIndex) {
        synchronized (locks[companyIndex]) {
            return remaining[companyIndex];
        }
    }
}

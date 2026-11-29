package com.placewise;

/**
 * THE BUG: check-then-act without a lock. Two threads can both see "1 seat left", both pass the check,
 * and both take the seat, so more seats are given out than exist.
 */
public class UnsafeSeatAllocator implements SeatAllocator {

    private final int[] remaining; // shared and unprotected: that is the bug
    private final Runnable window;

    public UnsafeSeatAllocator(int[] seats, Runnable window) {
        this.remaining = seats.clone();
        this.window = window;
    }

    @Override
    public boolean tryAllocate(int companyIndex) {
        if (remaining[companyIndex] > 0) {   // CHECK
            window.run();                    // other threads run here and pass the same check
            remaining[companyIndex]--;       // ACT: too late
            return true;
        }
        return false;
    }
}

package com.placewise;

/** Gives out seats of several companies. The race demo compares an unsafe and a safe version. */
public interface SeatAllocator {

    /** Takes one seat of the company if one is left. Returns true when a seat was given. */
    boolean tryAllocate(int companyIndex);
}

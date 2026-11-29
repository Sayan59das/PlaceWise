package com.placewise;

/** Where an application stands. */
public enum ApplicationStatus {
    APPLIED,    // just submitted
    SELECTED,   // holds a seat
    REJECTED,   // not eligible, or a duplicate
    WAITLISTED, // eligible, but every seat is held by a better-ranked student
    WITHDRAWN   // the student gave the seat (or the waitlist place) back
}

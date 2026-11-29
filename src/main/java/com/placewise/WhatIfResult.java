package com.placewise;

import java.util.ArrayList;
import java.util.List;

/** The outcome of a what-if scenario. A simple holder of values. */
public class WhatIfResult {

    public final Student original;
    public final Student scenario;                                // the improved copy
    public final List<Company> alreadyEligible = new ArrayList<>();
    public final List<Company> newlyUnlocked = new ArrayList<>();
    public final List<Company> stillBlocked = new ArrayList<>();

    public WhatIfResult(Student original, Student scenario) {
        this.original = original;
        this.scenario = scenario;
    }
}

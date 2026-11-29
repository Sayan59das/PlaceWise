package com.placewise;

/** Threads wait here until open() is called, so they all start at the same moment. */
public class StartGate {

    private boolean open = false; // only used while holding the lock of "this"

    public synchronized void open() {
        open = true;
        notifyAll();
    }

    public synchronized void awaitOpen() throws InterruptedException {
        while (!open) {
            wait();
        }
    }
}

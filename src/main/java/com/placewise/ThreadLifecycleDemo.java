package com.placewise;

import java.util.ArrayList;
import java.util.List;

/**
 * Walks one worker thread through all six states of Thread.State while the main thread watches:
 * NEW, RUNNABLE, BLOCKED, WAITING, TIMED_WAITING, TERMINATED.
 */
public class ThreadLifecycleDemo {

    private static final long SLEEP_MILLIS = 300;
    private static final long TIMEOUT_NANOS = 10_000_000_000L;

    private final Object lock = new Object();
    private volatile boolean spinning = true; // volatile: the worker must see main's write promptly
    private boolean released = false;         // only used while holding "lock"

    public List<Thread.State> run() throws InterruptedException {
        List<Thread.State> seen = new ArrayList<>();
        Thread worker = new Thread(new Worker(), "lifecycle-worker");
        seen.add(worker.getState());                        // NEW
        synchronized (lock) {                               // main holds the lock on purpose
            worker.start();
            awaitState(worker, Thread.State.RUNNABLE, seen);
            spinning = false;                               // worker now tries to enter synchronized(lock)...
            awaitState(worker, Thread.State.BLOCKED, seen); // ...and cannot, because main still holds it
        }                                                   // main lets go; worker enters and calls wait()
        awaitState(worker, Thread.State.WAITING, seen);
        synchronized (lock) {
            released = true;
            lock.notifyAll();                               // worker wakes, leaves wait(), goes to sleep
        }
        awaitState(worker, Thread.State.TIMED_WAITING, seen);
        worker.join();                                      // main waits here until the worker ends
        seen.add(worker.getState());                        // TERMINATED
        return seen;
    }

    /** What the worker thread does. */
    private class Worker implements Runnable {

        @Override
        public void run() {
            while (spinning) {
                Thread.onSpinWait();
            }
            synchronized (lock) {
                while (!released) {
                    try {
                        lock.wait();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return;
                    }
                }
            }
            try {
                Thread.sleep(SLEEP_MILLIS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    /** Checks the worker's state every millisecond until it is the wanted one (at most 10 seconds). */
    private static void awaitState(Thread worker, Thread.State wanted, List<Thread.State> seen)
            throws InterruptedException {
        long deadline = System.nanoTime() + TIMEOUT_NANOS;
        while (worker.getState() != wanted) {
            if (System.nanoTime() > deadline) {
                throw new IllegalStateException("The worker never reached " + wanted);
            }
            Thread.sleep(1);
        }
        seen.add(wanted);
    }

    public static String explain(Thread.State state) {
        switch (state) {
            case NEW:
                return "created with new Thread(...), start() not called yet";
            case RUNNABLE:
                return "running (or ready to run) - here it spins on a volatile flag";
            case BLOCKED:
                return "waiting to enter a synchronized block whose lock another thread holds";
            case WAITING:
                return "inside Object.wait(): sleeps until another thread calls notify";
            case TIMED_WAITING:
                return "inside Thread.sleep(ms): sleeps for a fixed time";
            default: // TERMINATED
                return "run() finished; main saw this after join() returned";
        }
    }
}

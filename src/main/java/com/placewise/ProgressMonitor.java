package com.placewise;

import java.io.PrintStream;

/**
 * Counts submitted and processed applications, and (when started) prints a progress line every
 * interval from a DAEMON thread: the program never waits for a daemon thread when it ends.
 */
public class ProgressMonitor implements Runnable {

    private final PrintStream out;
    private final BoundedQueue<Application> queue;
    private final int totalApplications;
    private final long intervalMillis;
    private long submitted = 0;          // only used while holding the lock of "this"
    private long processed = 0;
    private volatile boolean running = true; // written by main, read by the monitor thread
    private Thread thread;

    public ProgressMonitor(PrintStream out, BoundedQueue<Application> queue, int totalApplications,
                           long intervalMillis) {
        this.out = out;
        this.queue = queue;
        this.totalApplications = totalApplications;
        this.intervalMillis = intervalMillis;
    }

    public synchronized void submitted() {
        submitted++;
    }

    public synchronized void processed() {
        processed++;
    }

    public synchronized long getSubmitted() {
        return submitted;
    }

    public synchronized long getProcessed() {
        return processed;
    }

    public Thread start() {
        thread = new Thread(this, "progress-monitor");
        thread.setDaemon(true);
        thread.start();
        return thread;
    }

    public void stop() throws InterruptedException {
        running = false;
        if (thread != null) {
            thread.interrupt();
            thread.join();
        }
    }

    @Override
    public void run() {
        while (running) {
            try {
                Thread.sleep(intervalMillis);
            } catch (InterruptedException e) {
                return; // stop() interrupted the sleep: leave quietly
            }
            if (running) {
                out.println("  [progress] submitted " + getSubmitted() + ", processed " + getProcessed() + " of "
                        + totalApplications + " applications, queue " + queue.size() + "/" + queue.capacity());
            }
        }
    }
}

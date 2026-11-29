package com.placewise;

import java.util.List;

/** A PRODUCER thread: waits at the start gate, then puts its students' applications into the queue. */
public class StudentApplicant implements Runnable {

    private final List<Application> plan;
    private final BoundedQueue<Application> queue;
    private final AuditLog audit;
    private final ProgressMonitor progress;
    private final StartGate gate;

    public StudentApplicant(List<Application> plan, BoundedQueue<Application> queue, AuditLog audit,
                            ProgressMonitor progress, StartGate gate) {
        this.plan = plan;
        this.queue = queue;
        this.audit = audit;
        this.progress = progress;
        this.gate = gate;
    }

    @Override
    public void run() {
        try {
            gate.awaitOpen();
            for (Application application : plan) {
                audit.log(AuditLog.APPLICATION, application.getStudent().getRollNo() + " -> "
                        + application.getCompany().getName());
                queue.put(application); // waits while the queue is full
                progress.submitted();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt(); // restore the flag and stop: we were asked to shut down
        }
    }
}

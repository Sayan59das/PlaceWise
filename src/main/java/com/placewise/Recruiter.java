package com.placewise;

import java.util.Map;

/**
 * A CONSUMER thread: takes applications from the queue, checks eligibility and hands the eligible
 * ones to the company's board. It stops when the queue is closed and empty.
 */
public class Recruiter implements Runnable {

    private final BoundedQueue<Application> queue;
    private final Map<Long, CompanyBoard> boards;
    private final EligibilityChecker checker;
    private final AuditLog audit;
    private final ProgressMonitor progress;

    public Recruiter(BoundedQueue<Application> queue, Map<Long, CompanyBoard> boards, EligibilityChecker checker,
                     AuditLog audit, ProgressMonitor progress) {
        this.queue = queue;
        this.boards = boards;
        this.checker = checker;
        this.audit = audit;
        this.progress = progress;
    }

    @Override
    public void run() {
        try {
            Application next = queue.take();
            while (next != null) {
                process(next);
                progress.processed();
                next = queue.take();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt(); // restore the flag and stop: we were asked to shut down
        }
    }

    private void process(Application application) {
        String roll = application.getStudent().getRollNo();
        String company = application.getCompany().getName();
        EligibilityResult result = checker.check(application.getStudent(), application.getCompany());
        String verdict = "NOT ELIGIBLE";
        if (result.eligible) {
            verdict = "ELIGIBLE";
        }
        audit.log(AuditLog.ELIGIBILITY_CHECK, roll + " vs " + company + " -> " + verdict);
        if (!result.eligible) {
            application.setStatus(ApplicationStatus.REJECTED);
            audit.log(AuditLog.REJECTED, roll + " -> " + company + ": " + String.join("; ", result.failedReasons));
            return;
        }
        CompanyBoard board = boards.get(application.getCompany().getId());
        for (CompanyBoard.Decision decision : board.admit(application)) {
            audit.log(decision.event, decision.message); // logged after the board's lock is released
        }
    }
}

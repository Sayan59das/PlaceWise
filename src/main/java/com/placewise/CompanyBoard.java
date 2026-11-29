package com.placewise;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.PriorityQueue;
import java.util.Set;

/**
 * The seats of ONE company during a drive, protected by that company's own lock.
 *
 * Two priority queues: "selected" holds at most "seats" applications with the WORST-ranked on top,
 * so the weakest seat holder is found at once with peek(); "waitlist" has the BEST-ranked on top.
 * After any order of arrivals, the selected students are exactly the best ones seen so far,
 * so the result never depends on which thread was faster.
 *
 * admit() and withdraw() never write to the audit log while holding the lock: they RETURN what they
 * decided and the caller logs it after the lock is released. A thread never asks for a second lock
 * while holding one, so a deadlock is impossible.
 */
public class CompanyBoard {

    /** Best-ranked first: the ranking order of the students (a lambda implementing Comparator). */
    private static final Comparator<Application> BEST_FIRST = (a, b) -> a.getStudent().compareTo(b.getStudent());

    /** Something the board decided, to be written to the audit log later. */
    public static class Decision {
        public final String event;
        public final String message;

        Decision(String event, Application application, String detail) {
            this.event = event;
            this.message = application.getStudent().getRollNo() + " -> " + application.getCompany().getName()
                    + ": " + detail;
        }
    }

    private final Company company;
    private final Object lock = new Object(); // the one lock of this company
    private final PriorityQueue<Application> selected;
    private final PriorityQueue<Application> waitlist = new PriorityQueue<>(BEST_FIRST);
    private final Set<String> seenStudents = new HashSet<>(); // to spot duplicate applications

    public CompanyBoard(Company company) {
        this.company = company;
        this.selected = new PriorityQueue<>(Math.max(1, company.getSeats()), BEST_FIRST.reversed());
    }

    public Company getCompany() {
        return company;
    }

    /** An ELIGIBLE application arrives: give it a seat, swap it in, or put it on the waitlist. */
    public List<Decision> admit(Application application) {
        if (application.getCompany().getId() != company.getId()) {
            throw new IllegalArgumentException("Application is for another company: " + application);
        }
        synchronized (lock) {
            List<Decision> decisions = new ArrayList<>();
            String roll = application.getStudent().getRollNo();
            if (!seenStudents.add(roll)) { // add() returns false when this student already applied here
                application.setStatus(ApplicationStatus.REJECTED);
                decisions.add(new Decision(AuditLog.REJECTED, application, "duplicate application"));
                return decisions;
            }
            Application worst = selected.peek();
            if (selected.size() < company.getSeats()) {
                select(application, "seat available", decisions);
            } else if (worst != null && BEST_FIRST.compare(application, worst) < 0) {
                selected.poll();                                 // the newcomer is better:
                worst.setStatus(ApplicationStatus.WAITLISTED);   // the weakest holder moves to the waitlist
                waitlist.add(worst);
                decisions.add(new Decision(AuditLog.WAITLISTED, worst, "displaced by better-ranked " + roll));
                select(application, "outranks " + worst.getStudent().getRollNo(), decisions);
            } else {
                application.setStatus(ApplicationStatus.WAITLISTED);
                waitlist.add(application);
                decisions.add(new Decision(AuditLog.WAITLISTED, application, "all seats held by better-ranked students"));
            }
            return decisions;
        }
    }

    /** The student gives the seat back; in the same locked step the best waiting student is promoted. */
    public List<Decision> withdraw(Application application) {
        synchronized (lock) {
            List<Decision> decisions = new ArrayList<>();
            if (removeFrom(selected, application)) {
                application.setStatus(ApplicationStatus.WITHDRAWN);
                decisions.add(new Decision(AuditLog.WITHDRAWN, application, "gave back a seat"));
                Application next = waitlist.poll();
                if (next != null) {
                    select(next, "promoted from waitlist after withdrawal by "
                            + application.getStudent().getRollNo(), decisions);
                }
            } else if (removeFrom(waitlist, application)) {
                application.setStatus(ApplicationStatus.WITHDRAWN);
                decisions.add(new Decision(AuditLog.WITHDRAWN, application, "left the waitlist"));
            }
            return decisions;
        }
    }

    /** A copy of the selected applications, best first. */
    public List<Application> getSelected() {
        synchronized (lock) {
            return sortedCopy(selected);
        }
    }

    /** A copy of the waitlist, best first. */
    public List<Application> getWaitlisted() {
        synchronized (lock) {
            return sortedCopy(waitlist);
        }
    }

    public int selectedCount() {
        synchronized (lock) {
            return selected.size();
        }
    }

    /** A PriorityQueue only knows its top element, so we copy it into a list and sort the list. */
    private static List<Application> sortedCopy(PriorityQueue<Application> queue) {
        List<Application> list = new ArrayList<>(queue);
        list.sort(BEST_FIRST);
        return list;
    }

    private void select(Application application, String reason, List<Decision> decisions) {
        application.setStatus(ApplicationStatus.SELECTED);
        selected.add(application);
        decisions.add(new Decision(AuditLog.SELECTED, application, reason));
    }

    /** Removes this exact application (same object) with an Iterator. */
    private static boolean removeFrom(PriorityQueue<Application> queue, Application target) {
        Iterator<Application> it = queue.iterator();
        while (it.hasNext()) {
            if (it.next() == target) {
                it.remove();
                return true;
            }
        }
        return false;
    }
}

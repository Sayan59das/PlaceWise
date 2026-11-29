package com.placewise;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * With threads you cannot test "the output equals this exact list", because timing varies.
 * You test what must ALWAYS be true. An empty list of violations means the drive was correct.
 */
public class DriveInvariants {

    public static List<String> check(PlacementDrive drive, EligibilityChecker checker) {
        Map<Company, List<Application>> selected = new LinkedHashMap<>();
        Map<Company, List<Application>> waitlisted = new LinkedHashMap<>();
        for (CompanyBoard board : drive.getBoards()) {
            selected.put(board.getCompany(), board.getSelected());
            waitlisted.put(board.getCompany(), board.getWaitlisted());
        }
        return check(drive.getApplications(), selected, waitlisted, checker);
    }

    /** The same check on plain lists: every application, and per company who is selected and who waits. */
    public static List<String> check(List<Application> applications, Map<Company, List<Application>> selected,
                                     Map<Company, List<Application>> waitlisted, EligibilityChecker checker) {
        List<String> violations = new ArrayList<>();
        checkBoards(selected, waitlisted, violations);
        checkApplications(applications, checker, violations);
        checkBoardsMatchStatuses(applications, selected, waitlisted, violations);
        return violations;
    }

    /** No company over its seats, no free seat while someone waits, nobody waiting outranks a seat holder. */
    private static void checkBoards(Map<Company, List<Application>> selectedByCompany,
                                    Map<Company, List<Application>> waitlistedByCompany, List<String> violations) {
        for (Company company : selectedByCompany.keySet()) {
            String name = company.getName();
            int seats = company.getSeats();
            List<Application> selected = selectedByCompany.get(company);
            List<Application> waitlisted = waitlistedByCompany.get(company);
            if (selected.size() > seats) {
                violations.add(name + ": " + selected.size() + " selected but only " + seats + " seats");
            }
            if (!waitlisted.isEmpty() && selected.size() < seats) {
                violations.add(name + ": has a free seat while students are waitlisted");
            }
            if (!selected.isEmpty() && !waitlisted.isEmpty()) {
                Application worstSelected = selected.get(selected.size() - 1);
                Application bestWaiting = waitlisted.get(0);
                if (worstSelected.getStudent().compareTo(bestWaiting.getStudent()) >= 0) {
                    violations.add(name + ": waitlisted " + bestWaiting.getStudent().getRollNo()
                            + " outranks selected " + worstSelected.getStudent().getRollNo());
                }
            }
        }
    }

    private static void checkApplications(List<Application> applications, EligibilityChecker checker,
                                          List<String> violations) {
        // group the applications by (student, company)
        Map<String, List<Application>> byPair = new HashMap<>();
        for (Application application : applications) {
            List<Application> group = byPair.get(application.key());
            if (group == null) {
                group = new ArrayList<>();
                byPair.put(application.key(), group);
            }
            group.add(application);
        }
        for (Application application : applications) {
            ApplicationStatus status = application.getStatus();
            if (status == ApplicationStatus.APPLIED) {
                violations.add(application + " never reached a final status");
            }
            boolean eligible = checker.isEligible(application.getStudent(), application.getCompany());
            if (isLive(status) && !eligible) {
                violations.add(application + " but the student is not eligible");
            }
            if (status == ApplicationStatus.REJECTED && eligible && countLive(byPair.get(application.key())) == 0) {
                violations.add(application + " was rejected although eligible and not a duplicate");
            }
        }
        for (List<Application> group : byPair.values()) {
            String roll = group.get(0).getStudent().getRollNo();
            long companyId = group.get(0).getCompany().getId();
            int selected = 0;
            for (Application application : group) {
                if (application.getStatus() == ApplicationStatus.SELECTED) {
                    selected++;
                }
            }
            int live = countLive(group);
            if (selected > 1) {
                violations.add(roll + " selected " + selected + " times at company " + companyId);
            }
            if (live > 1) {
                violations.add(roll + " holds " + live + " live applications at company " + companyId);
            }
        }
    }

    /** "Live" means the application holds or held a place: selected, waitlisted or withdrawn. */
    private static boolean isLive(ApplicationStatus status) {
        return status == ApplicationStatus.SELECTED || status == ApplicationStatus.WAITLISTED
                || status == ApplicationStatus.WITHDRAWN;
    }

    private static int countLive(List<Application> applications) {
        int live = 0;
        for (Application application : applications) {
            if (isLive(application.getStatus())) {
                live++;
            }
        }
        return live;
    }

    /** The status of each application must agree with where it sits on its company's board. */
    private static void checkBoardsMatchStatuses(List<Application> applications,
                                                 Map<Company, List<Application>> selected,
                                                 Map<Company, List<Application>> waitlisted, List<String> violations) {
        Set<Application> onBoardSelected = new HashSet<>();
        Set<Application> onBoardWaiting = new HashSet<>();
        for (List<Application> list : selected.values()) {
            onBoardSelected.addAll(list);
        }
        for (List<Application> list : waitlisted.values()) {
            onBoardWaiting.addAll(list);
        }
        for (Application application : applications) {
            boolean isSelected = application.getStatus() == ApplicationStatus.SELECTED;
            boolean waiting = application.getStatus() == ApplicationStatus.WAITLISTED;
            if (isSelected != onBoardSelected.contains(application)) {
                violations.add(application + ": status and company board disagree about the seat");
            }
            if (waiting != onBoardWaiting.contains(application)) {
                violations.add(application + ": status and company board disagree about the waitlist");
            }
        }
    }
}

package com.placewise;

import java.util.List;
import java.util.Map;

/** Phase 2 of a drive: these selected students give their seats back. */
public class WithdrawalWorker implements Runnable {

    private final List<Application> withdrawals;
    private final Map<Long, CompanyBoard> boards;
    private final AuditLog audit;

    public WithdrawalWorker(List<Application> withdrawals, Map<Long, CompanyBoard> boards, AuditLog audit) {
        this.withdrawals = withdrawals;
        this.boards = boards;
        this.audit = audit;
    }

    @Override
    public void run() {
        for (Application application : withdrawals) {
            CompanyBoard board = boards.get(application.getCompany().getId());
            for (CompanyBoard.Decision decision : board.withdraw(application)) {
                audit.log(decision.event, decision.message);
            }
        }
    }
}

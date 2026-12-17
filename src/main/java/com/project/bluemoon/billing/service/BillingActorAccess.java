package com.project.bluemoon.billing.service;

import com.project.bluemoon.security.CurrentAccount;
import org.springframework.stereotype.Component;

/**
 * Adapter phân quyền nội bộ trong billing/service dựa trên {@link CurrentAccount}.
 */
@Component
class BillingActorAccess {
    private final CurrentAccount currentAccount;

    BillingActorAccess(CurrentAccount currentAccount) {
        this.currentAccount = currentAccount;
    }

    long requireAccountantAccountId() {
        return currentAccount.requireActive("ACCOUNTANT");
    }

    long requireStaffViewerAccountId() {
        return currentAccount.requireActive("MANAGER", "ACCOUNTANT");
    }

    BillingActor requireInvoiceViewer() {
        CurrentAccount.ActiveAccount actor =
                currentAccount.requireActiveAccount("MANAGER", "ACCOUNTANT", "USER");
        boolean staff = actor.hasRole("MANAGER") || actor.hasRole("ACCOUNTANT");
        return new BillingActor(actor.accountId(), actor.personId(), staff);
    }

    record BillingActor(long accountId, Long personId, boolean staff) {}
}

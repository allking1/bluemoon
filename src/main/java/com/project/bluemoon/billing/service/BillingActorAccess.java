package com.project.bluemoon.billing.service;

import com.project.bluemoon.security.CurrentAccount;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

/**
 * Adapter tạm nội bộ trong billing/service để bọc điểm chặn B2 (CurrentAccount.requireActiveAccount).
 * Luồng MANAGER / ACCOUNTANT hoạt động đủ 100%; luồng USER tạm trả 403 cho tới khi B2 được mở.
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

    BillingActor requireInvoiceViewer() {
        currentAccount.requireActive("MANAGER", "ACCOUNTANT", "USER");
        try {
            long staffAccountId = currentAccount.requireActive("MANAGER", "ACCOUNTANT");
            return new BillingActor(staffAccountId, null, true);
        } catch (AccessDeniedException ex) {
            // [BLOCKED-BY-@Phuc: B2] Khi Phuc thêm CurrentAccount.requireActiveAccount("MANAGER", "ACCOUNTANT", "USER"),
            // đổi thân hàm này thành:
            // CurrentAccount.ActiveAccount actor = currentAccount.requireActiveAccount("MANAGER", "ACCOUNTANT", "USER");
            // boolean staff = actor.hasRole("MANAGER") || actor.hasRole("ACCOUNTANT");
            // return new BillingActor(actor.accountId(), actor.personId(), staff);
            throw new AccessDeniedException(
                    "USER invoice lookup is temporarily blocked pending security B2 (CurrentAccount.requireActiveAccount)",
                    ex);
        }
    }

    record BillingActor(long accountId, Long personId, boolean staff) {}
}
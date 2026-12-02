package com.project.bluemoon.residency.api;

import com.project.bluemoon.shared.exception.BusinessException;
import com.project.bluemoon.shared.exception.ResourceNotFoundException;
import java.time.LocalDate;
import org.springframework.transaction.IllegalTransactionStateException;

/**
 * Cross-module read contract for checking household validity in the Residency module.
 */
public interface HouseholdLookup {

    /**
     * Evaluates whether a household is valid on {@code effectiveOn}.
     *
     * <p>Validity is defined over the half-open interval {@code [startedOn, closedOn)}, where
     * {@code startedOn} is the earliest {@code validFrom} date among {@code HEAD} memberships of
     * the household (preserved across head transfers) and {@code closedOn} is {@code null} while
     * the household remains active. Unit occupancy is not required on {@code effectiveOn}, and
     * backdated evaluations strictly before {@code closedOn} remain eligible even after the
     * household is closed.
     *
     * <p>This lookup is read-only, acquires no database row locks, and performs no HTTP role
     * checks; calling modules must enforce authorization at their own use-case boundaries.
     *
     * @param householdId target household ID
     * @param effectiveOn target date to evaluate
     * @return household eligibility snapshot on {@code effectiveOn}
     * @throws BusinessException         with code {@code "INVALID_EFFECTIVE_DATE"} (422) if {@code effectiveOn} is {@code null}
     * @throws ResourceNotFoundException (404) if no household exists with {@code householdId}
     */
    HouseholdEligibility findEligibilityOn(long householdId, LocalDate effectiveOn);

    /**
     * Evaluates whether a household is valid on {@code effectiveOn} while holding a shared row lock
     * ({@code PESSIMISTIC_READ} / {@code FOR SHARE}) on the {@code household} record within the
     * caller's active transaction ({@code Propagation.MANDATORY}).
     *
     * <p>Holding the shared lock serializes this lookup with concurrent household closure
     * ({@code FOR UPDATE}): if the caller acquires {@code FOR SHARE} first, closure must wait until
     * the caller's transaction completes; if a closing transaction already holds {@code FOR UPDATE},
     * this lookup waits until that closure commits and reads the latest committed {@code closedOn}.
     *
     * <p>Calling this method without an active enclosing transaction throws
     * {@link IllegalTransactionStateException} so locks are never acquired and immediately released
     * in a short-lived transaction. Performs no HTTP role checks.
     *
     * @param householdId target household ID
     * @param effectiveOn target date to evaluate
     * @return household eligibility snapshot on {@code effectiveOn}
     * @throws IllegalTransactionStateException if invoked without an active enclosing transaction
     * @throws BusinessException                with code {@code "INVALID_EFFECTIVE_DATE"} (422) if {@code effectiveOn} is {@code null}
     * @throws ResourceNotFoundException        (404) if no household exists with {@code householdId}
     */
    HouseholdEligibility findEligibilityOnForShare(long householdId, LocalDate effectiveOn);
}

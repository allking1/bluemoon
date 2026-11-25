package com.project.bluemoon.residency.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.project.bluemoon.shared.exception.ConflictException;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.sql.SQLNonTransientConnectionException;
import java.sql.SQLTransactionRollbackException;
import java.sql.SQLTransientConnectionException;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;

class ResidencyDeadlockRetryExecutorTest {

    @Test
    void retriesMysql1213DeadlockVictimInFreshReadCommittedTransactionsAndCommits() {
        PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);
        SimpleTransactionStatus tx1Status = new SimpleTransactionStatus();
        SimpleTransactionStatus tx2Status = new SimpleTransactionStatus();
        when(txManager.getTransaction(any())).thenReturn(tx1Status, tx2Status);

        ResidencyDeadlockRetryExecutor executor = new ResidencyDeadlockRetryExecutor(txManager);
        AtomicInteger attempts = new AtomicInteger();

        String result = executor.executeReadCommitted(() -> {
            if (attempts.incrementAndGet() == 1) {
                throw deadlock1213Exception();
            }
            return "committed";
        });

        assertEquals("committed", result);
        assertEquals(2, attempts.get());

        ArgumentCaptor<TransactionDefinition> defCaptor = ArgumentCaptor.forClass(TransactionDefinition.class);
        verify(txManager, times(2)).getTransaction(defCaptor.capture());
        defCaptor.getAllValues().forEach(def -> {
            assertEquals(TransactionDefinition.ISOLATION_READ_COMMITTED, def.getIsolationLevel());
            assertEquals(TransactionDefinition.PROPAGATION_REQUIRED, def.getPropagationBehavior());
        });
        verify(txManager).rollback(tx1Status);
        verify(txManager).commit(tx2Status);
    }

    @Test
    void stopsAndRethrowsWhenMysql1213ExceedsMaxAttempts() {
        ResidencyDeadlockRetryExecutor executor = ResidencyDeadlockRetryExecutor.directForTest();
        AtomicInteger attempts = new AtomicInteger();
        CannotAcquireLockException last = deadlock1213Exception();

        CannotAcquireLockException thrown = assertThrows(CannotAcquireLockException.class,
                () -> executor.executeReadCommitted(() -> {
                    attempts.incrementAndGet();
                    throw last;
                }));

        assertSame(last, thrown);
        assertEquals(ResidencyDeadlockRetryExecutor.MAX_ATTEMPTS, attempts.get());
    }

    @Test
    void doesNotRetryNonDeadlockOrUnknownCommitErrors() {
        ResidencyDeadlockRetryExecutor executor = ResidencyDeadlockRetryExecutor.directForTest();

        RuntimeException[] nonRetryable = new RuntimeException[] {
                new ConflictException("PERSON_MEMBERSHIP_OVERLAP", "overlap"),
                new DataIntegrityViolationException("dup",
                        new SQLIntegrityConstraintViolationException("Duplicate entry", "23000", 1062)),
                new CannotAcquireLockException("lock wait timeout",
                        new SQLException("Lock wait timeout exceeded; try restarting transaction", "HY000", 1205)),
                new CannotAcquireLockException("connection drop",
                        new SQLTransientConnectionException("Communications link failure", "08S01", 0)),
                new DataAccessResourceFailureException("connection closed",
                        new SQLNonTransientConnectionException("Connection closed", "08003", 0)),
                new DataAccessResourceFailureException("wrapped 1213 on resource failure",
                        new SQLTransactionRollbackException("Deadlock", "40001", 1213))
        };

        for (RuntimeException expected : nonRetryable) {
            AtomicInteger attempts = new AtomicInteger();
            RuntimeException thrown = assertThrows(RuntimeException.class,
                    () -> executor.executeReadCommitted(() -> {
                        attempts.incrementAndGet();
                        throw expected;
                    }));
            assertSame(expected, thrown);
            assertEquals(1, attempts.get(),
                    "Must not retry non-1213/unknown-commit error: " + expected.getClass().getSimpleName());
        }
    }

    @Test
    void doesNotRetryWhenOuterTransactionIsAlreadyActive() {
        ResidencyDeadlockRetryExecutor executor = ResidencyDeadlockRetryExecutor.directForTest();
        AtomicInteger attempts = new AtomicInteger();
        CannotAcquireLockException deadlock = deadlock1213Exception();

        boolean previous = TransactionSynchronizationManager.isActualTransactionActive();
        TransactionSynchronizationManager.setActualTransactionActive(true);
        try {
            CannotAcquireLockException thrown = assertThrows(CannotAcquireLockException.class,
                    () -> executor.executeReadCommitted(() -> {
                        attempts.incrementAndGet();
                        throw deadlock;
                    }));
            assertSame(deadlock, thrown);
            assertEquals(1, attempts.get());
        } finally {
            TransactionSynchronizationManager.setActualTransactionActive(previous);
        }
    }

    private static CannotAcquireLockException deadlock1213Exception() {
        return new CannotAcquireLockException(
                "Deadlock found when trying to get lock",
                new SQLTransactionRollbackException(
                        "Deadlock found when trying to get lock; try restarting transaction",
                        "40001",
                        1213));
    }
}

package com.project.bluemoon.residency.service;

import java.sql.SQLException;
import java.sql.SQLNonTransientConnectionException;
import java.sql.SQLTransientConnectionException;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Executes residency write use cases in a fresh {@code READ_COMMITTED} transaction and retries
 * the entire use case only when MySQL rolls back the transaction as deadlock victim ({@code 1213}).
 */
@Component
class ResidencyDeadlockRetryExecutor {

    static final int MAX_ATTEMPTS = 3;
    private static final int MYSQL_DEADLOCK_ERROR_CODE = 1213;
    private static final String MYSQL_DEADLOCK_SQL_STATE = "40001";
    private static final Logger log = LoggerFactory.getLogger(ResidencyDeadlockRetryExecutor.class);

    private final TransactionOperations readCommittedTx;

    @Autowired
    ResidencyDeadlockRetryExecutor(PlatformTransactionManager transactionManager) {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRED);
        this.readCommittedTx = template;
    }

    ResidencyDeadlockRetryExecutor(TransactionOperations readCommittedTx) {
        this.readCommittedTx = readCommittedTx;
    }

    static ResidencyDeadlockRetryExecutor directForTest() {
        return new ResidencyDeadlockRetryExecutor(new TransactionOperations() {
            @Override
            public <T> T execute(TransactionCallback<T> action) {
                return action.doInTransaction(new SimpleTransactionStatus());
            }
        });
    }

    <T> T executeReadCommitted(Supplier<T> useCase) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            // Do not retry inside an active outer transaction; a rollback already marks it rollback-only.
            return readCommittedTx.execute(status -> useCase.get());
        }
        for (int attempt = 1; ; attempt++) {
            try {
                return readCommittedTx.execute(status -> useCase.get());
            } catch (RuntimeException ex) {
                if (attempt >= MAX_ATTEMPTS || !isMySqlDeadlockVictim(ex)) {
                    throw ex;
                }
                log.warn("Retrying residency write use case in a fresh transaction after MySQL 1213 deadlock "
                        + "(attempt {}/{})", attempt, MAX_ATTEMPTS);
            }
        }
    }

    static boolean isMySqlDeadlockVictim(Throwable ex) {
        if (ex instanceof DataAccessResourceFailureException) {
            return false;
        }
        Set<Throwable> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        Throwable current = ex;
        while (current != null && visited.add(current)) {
            if (current instanceof SQLTransientConnectionException
                    || current instanceof SQLNonTransientConnectionException) {
                return false;
            }
            if (current instanceof SQLException sqlEx
                    && sqlEx.getErrorCode() == MYSQL_DEADLOCK_ERROR_CODE
                    && MYSQL_DEADLOCK_SQL_STATE.equals(sqlEx.getSQLState())) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }
}

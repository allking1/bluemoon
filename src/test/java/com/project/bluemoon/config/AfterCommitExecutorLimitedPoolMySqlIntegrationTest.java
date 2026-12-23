package com.project.bluemoon.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Pool chỉ 2 kết nối, nhiều request commit cùng lúc: listener sau commit không được chiếm thêm kết nối
 * trong khi request còn giữ kết nối của mình.
 */
@SpringBootTest(properties = {
        "bluemoon.async.enabled=true",
        "spring.datasource.hikari.maximum-pool-size=2",
        "spring.datasource.hikari.connection-timeout=5000"
})
@AutoConfigureMockMvc
class AfterCommitExecutorLimitedPoolMySqlIntegrationTest {
    private static final int REQUESTS = 8;

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired JdbcTemplate jdbc;

    private final String prefix = "pool" + UUID.randomUUID().toString().substring(0, 8);

    @Test
    void concurrentRegistrationsDoNotExhaustThePoolAndStillNotifyAdmins() throws Exception {
        insertAdmin();
        ExecutorService pool = Executors.newFixedThreadPool(REQUESTS);
        CountDownLatch start = new CountDownLatch(1);
        long startedAt = System.nanoTime();
        try {
            List<Future<Integer>> futures = new ArrayList<>();
            for (int i = 0; i < REQUESTS; i++) {
                String body = mapper.writeValueAsString(Map.of(
                        "username", prefix + i, "password", "TestPass@123", "claimedFullName", prefix));
                futures.add(pool.submit(() -> {
                    assertTrue(start.await(5, TimeUnit.SECONDS));
                    return mvc.perform(post("/api/v1/auth/register")
                                    .contentType(MediaType.APPLICATION_JSON).content(body))
                            .andReturn().getResponse().getStatus();
                }));
            }
            start.countDown();
            for (Future<Integer> future : futures) {
                assertEquals(201, future.get(20, TimeUnit.SECONDS));
            }
        } finally {
            pool.shutdownNow();
        }
        long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt);
        assertTrue(elapsedMs < 5000, "Requests waited for a connection timeout: " + elapsedMs + " ms");

        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (deliveredToAdmin() < REQUESTS && System.nanoTime() < deadline) {
            Thread.sleep(50);
        }
        assertEquals(REQUESTS, deliveredToAdmin());
    }

    private void insertAdmin() {
        jdbc.update("INSERT INTO person (full_name, version, created_at) VALUES (?, 0, UTC_TIMESTAMP(6))", prefix);
        jdbc.update("INSERT INTO user_account (username, password, person_id, status, failed_login_count, "
                + "credentials_version, version, created_at) SELECT ?, 'x', person_id, 'ACTIVE', 0, 0, 0, "
                + "UTC_TIMESTAMP(6) FROM person WHERE full_name = ?", prefix + "admin", prefix);
        jdbc.update("INSERT INTO user_role (account_id, role_id, assigned_by_account_id, assigned_at) "
                + "SELECT a.account_id, r.role_id, NULL, UTC_TIMESTAMP(6) FROM user_account a "
                + "JOIN app_role r ON r.role_code = 'ADMIN' WHERE a.username = ?", prefix + "admin");
    }

    private int deliveredToAdmin() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM notification_recipient n "
                + "JOIN user_account a ON a.account_id = n.recipient_account_id WHERE a.username = ?",
                Integer.class, prefix + "admin");
    }

    @AfterEach
    void cleanup() {
        String accounts = "(SELECT account_id FROM user_account WHERE username LIKE '" + prefix + "%')";
        List<Long> messages = jdbc.queryForList("SELECT message_id FROM notification_recipient "
                + "WHERE recipient_account_id IN " + accounts, Long.class);
        for (Long message : messages) {
            jdbc.update("DELETE FROM notification_recipient WHERE message_id = ?", message);
            jdbc.update("DELETE FROM notification_message_target WHERE message_id = ?", message);
            jdbc.update("DELETE FROM notification_message WHERE message_id = ?", message);
        }
        jdbc.update("DELETE FROM audit_log WHERE actor_account_id IN " + accounts);
        jdbc.update("DELETE FROM account_verification_request WHERE account_id IN " + accounts);
        jdbc.update("DELETE FROM user_role WHERE account_id IN " + accounts);
        jdbc.update("DELETE FROM user_account WHERE username LIKE '" + prefix + "%'");
        jdbc.update("DELETE FROM person WHERE full_name = ?", prefix);
    }
}

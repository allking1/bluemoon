package com.project.bluemoon.property.repository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.project.bluemoon.property.entity.UnitEntity;
import com.project.bluemoon.property.entity.UnitStatus;
import com.project.bluemoon.property.entity.UnitType;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Instant;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.jdbc.datasource.init.ScriptStatementFailedException;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(properties = {
        "spring.datasource.url=${TEST_DB_URL:jdbc:mysql://localhost:${TEST_DB_PORT:3306}/bluemoon_test?createDatabaseIfNotExist=true&useSSL=false&allowPublicKeyRetrieval=true}",
        "spring.datasource.username=${TEST_DB_USERNAME:${SPRING_DATASOURCE_USERNAME:root}}",
        "spring.datasource.password=${TEST_DB_PASSWORD:${SPRING_DATASOURCE_PASSWORD:}}",
        "spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver",
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.flyway.enabled=true"
})
@Transactional
@Sql("/property/manager_account.sql")
public class UnitRepositoryMySqlTest {
    private static final long TEST_ACCOUNT_ID = 910006L;
    private static final Instant NOW = Instant.parse("2026-10-30T00:00:00Z");
    @Autowired DataSource dataSource;
    @Autowired UnitRepository units;
    @Autowired EntityManager entityManager;

    @Test
    void savedDraftRoundTripsThroughMySql() {
        UnitEntity saved = units.saveAndFlush(unit("TEST-A-101", new BigDecimal("75.50")));
        Long id = saved.getId();
        assertNotNull(id);
        entityManager.clear();

        UnitEntity reloaded = units.findById(id).orElseThrow();
        assertEquals("TEST-A-101", reloaded.getUnitCode());
        assertEquals(UnitType.APARTMENT, reloaded.getUnitType());
        assertEquals(new BigDecimal("75.50"), reloaded.getBillableAreaM2());
        assertEquals(UnitStatus.DRAFT, reloaded.getStatus());
        assertEquals(NOW, reloaded.getCreatedAt());
    }

    @Test
    void duplicateCodeIsStoppedByDatabaseUniqueConstraint() {
        units.saveAndFlush(unit("TEST-DUP-101", new BigDecimal("75.50")));
        DataIntegrityViolationException ex = assertThrows(
                DataIntegrityViolationException.class,
                () -> units.saveAndFlush(unit("TEST-DUP-101", new BigDecimal("80.00"))));
        assertTrue(ex.getMostSpecificCause().getMessage().contains("uq_unit_code"));
    }

    private static UnitEntity unit(String code, BigDecimal area) {
        return new UnitEntity(code, (short) 1, UnitType.APARTMENT, area,
                TEST_ACCOUNT_ID, NOW);
    }

    @Test
    void zeroAreaIsRejectedByDatabaseCheck() {
        DataIntegrityViolationException ex = assertThrows(
                DataIntegrityViolationException.class,
                () -> units.saveAndFlush(unit("TEST-ZERO-AREA", BigDecimal.ZERO)));
        assertTrue(ex.getMostSpecificCause().getMessage().contains("ck_unit_area"));
    }

    @Test
    void unknownCreatorIsRejectedByForeignKey() {
        UnitEntity withoutCreator = new UnitEntity("TEST-NO-CREATOR",
                (short) 1, UnitType.APARTMENT, new BigDecimal("75.50"),
                910007L, NOW);
        DataIntegrityViolationException ex = assertThrows(
                DataIntegrityViolationException.class,
                () -> units.saveAndFlush(withoutCreator));
        assertTrue(ex.getMostSpecificCause().getMessage().contains("fk_unit_creator"));
    }

    @Test
    void activeWithoutActivationTimeIsRejectedByDatabaseCheck() {
        var script = new ResourceDatabasePopulator(
                new ClassPathResource("property/invalid_active_missing_time.sql"));
        ScriptStatementFailedException ex = assertThrows(
                ScriptStatementFailedException.class,
                () -> script.execute(dataSource));
        String message = ex.getCause() != null ? ex.getCause().getMessage() : ex.getMessage();
        assertTrue(message.contains("ck_unit_activation"));
    }
}

package com.project.bluemoon.property.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.project.bluemoon.identity.entity.AccountStatus;
import com.project.bluemoon.identity.entity.Person;
import com.project.bluemoon.identity.entity.RoleCode;
import com.project.bluemoon.identity.entity.UserAccount;
import com.project.bluemoon.identity.repository.AppRoleRepository;
import com.project.bluemoon.identity.repository.PersonRepository;
import com.project.bluemoon.identity.repository.UserAccountRepository;
import com.project.bluemoon.property.dto.request.AssignBillingResponsibilityRequest;
import com.project.bluemoon.property.dto.request.ClosePeriodRequest;
import com.project.bluemoon.property.dto.request.RecordOwnershipRequest;
import com.project.bluemoon.property.dto.request.TransferOwnershipRequest;
import com.project.bluemoon.property.entity.BillingResponsibilityEntity;
import com.project.bluemoon.property.entity.ResponsibilityType;
import com.project.bluemoon.property.entity.UnitEntity;
import com.project.bluemoon.property.entity.UnitOwnershipEntity;
import com.project.bluemoon.property.entity.UnitType;
import com.project.bluemoon.property.repository.BillingResponsibilityRepository;
import com.project.bluemoon.property.repository.UnitOwnershipRepository;
import com.project.bluemoon.property.repository.UnitRepository;
import com.project.bluemoon.security.UserPrincipal;
import com.project.bluemoon.shared.exception.ConflictException;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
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
class UnitOwnershipMySqlIntegrationTest {
    @Autowired UnitOwnershipService service;
    @Autowired UnitRepository units;
    @Autowired UnitOwnershipRepository ownerships;
    @Autowired BillingResponsibilityRepository responsibilities;
    @Autowired PersonRepository persons;
    @Autowired UserAccountRepository accounts;
    @Autowired AppRoleRepository roles;
    @Autowired PasswordEncoder encoder;
    @Autowired EntityManager em;

    private UserAccount manager;
    private Person personA;
    private Person personB;
    private Person personC;
    private UnitEntity activeUnit;

    @BeforeEach
    void setUp() {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        Person mgrPerson = persons.saveAndFlush(new Person("Mgr " + suffix));
        personA = persons.saveAndFlush(new Person("Owner A " + suffix));
        personB = persons.saveAndFlush(new Person("Owner B " + suffix));
        personC = persons.saveAndFlush(new Person("Owner C " + suffix));

        manager = new UserAccount("mgr_" + suffix, encoder.encode("pw"), AccountStatus.ACTIVE);
        manager.setPerson(mgrPerson);
        manager.addRole(roles.findByRoleCode(RoleCode.MANAGER).orElseThrow(), null);
        manager = accounts.saveAndFlush(manager);

        UserPrincipal principal = UserPrincipal.create(manager);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));

        activeUnit = newActiveUnit("B7-" + suffix);
    }

    @AfterEach
    void clearSecurity() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void halfOpenBoundariesWorkInRealMySqlQueriesAndMidMonthTransfer() {
        LocalDate start = LocalDate.of(2026, 1, 1);
        LocalDate transferDate = LocalDate.of(2026, 6, 15);

        var owned = service.recordOwnership(
                activeUnit.getId(),
                new RecordOwnershipRequest(personA.getId(), new BigDecimal("100.00"), start, null));
        service.assignBillingResponsibility(
                activeUnit.getId(),
                new AssignBillingResponsibilityRequest(
                        personA.getId(), ResponsibilityType.OWNER, owned.id(), start, null, "HD-A"));

        var transferred = service.transferOwnership(
                activeUnit.getId(),
                new TransferOwnershipRequest(
                        transferDate,
                        List.of(new TransferOwnershipRequest.NewOwnerShare(
                                personB.getId(), new BigDecimal("100.00"))),
                        personB.getId(),
                        "HD-B"));
        em.flush();
        em.clear();

        // Biên nửa mở [validFrom, validTo):
        assertEquals(List.of(personA.getId()),
                ownerships.findEffectiveByUnitIdOnDate(activeUnit.getId(), start)
                        .stream().map(UnitOwnershipEntity::getOwnerPersonId).toList());
        assertEquals(List.of(personA.getId()),
                ownerships.findEffectiveByUnitIdOnDate(activeUnit.getId(), transferDate.minusDays(1))
                        .stream().map(UnitOwnershipEntity::getOwnerPersonId).toList());
        assertEquals(List.of(personB.getId()),
                ownerships.findEffectiveByUnitIdOnDate(activeUnit.getId(), transferDate)
                        .stream().map(UnitOwnershipEntity::getOwnerPersonId).toList());

        assertEquals(personA.getId(),
                responsibilities.findEffectiveByUnitIdOnDate(activeUnit.getId(), transferDate.minusDays(1))
                        .orElseThrow().getResponsiblePersonId());
        assertEquals(personB.getId(),
                responsibilities.findEffectiveByUnitIdOnDate(activeUnit.getId(), transferDate)
                        .orElseThrow().getResponsiblePersonId());

        // Snapshot tháng 6 (ngày 01/06 -> A), tháng 7 (ngày 01/07 -> B):
        assertEquals(personA.getId(),
                service.findBillingRecipientForMonth(activeUnit.getId(), YearMonth.of(2026, 6))
                        .orElseThrow().responsiblePersonId());
        assertEquals(personB.getId(),
                service.findBillingRecipientForMonth(activeUnit.getId(), YearMonth.of(2026, 7))
                        .orElseThrow().responsiblePersonId());

        // Kiểm tra V8 audit đóng kỳ được lưu thật xuống DB trên cả ownership lẫn billing_responsibility:
        var oldOwnership = ownerships.findById(owned.id()).orElseThrow();
        assertEquals(transferDate, oldOwnership.getValidTo());
        assertEquals(manager.getId(), oldOwnership.getClosedByAccountId());
        assertNotNull(oldOwnership.getClosedAt());

        var oldResp = responsibilities.findEffectiveByUnitIdOnDate(activeUnit.getId(), start).orElseThrow();
        assertEquals(transferDate, oldResp.getValidTo());
        assertEquals(manager.getId(), oldResp.getClosedByAccountId());
        assertNotNull(oldResp.getClosedAt());
        assertEquals(1, transferred.size());
    }

    @Test
    void boundaryTransferOnFirstDayOfMonthAssignsNewOwnerFromThatMonth() {
        LocalDate start = LocalDate.of(2026, 1, 1);
        LocalDate boundary = LocalDate.of(2026, 7, 1);

        var owned = service.recordOwnership(
                activeUnit.getId(),
                new RecordOwnershipRequest(personA.getId(), null, start, null));
        service.assignBillingResponsibility(
                activeUnit.getId(),
                new AssignBillingResponsibilityRequest(
                        personA.getId(), ResponsibilityType.OWNER, owned.id(), start, null, null));

        service.transferOwnership(
                activeUnit.getId(),
                new TransferOwnershipRequest(
                        boundary,
                        List.of(new TransferOwnershipRequest.NewOwnerShare(personB.getId(), null)),
                        personB.getId(),
                        null));
        em.flush();
        em.clear();

        assertEquals(personA.getId(),
                service.findBillingRecipientForMonth(activeUnit.getId(), YearMonth.of(2026, 6))
                        .orElseThrow().responsiblePersonId());
        assertEquals(personB.getId(),
                service.findBillingRecipientForMonth(activeUnit.getId(), YearMonth.of(2026, 7))
                        .orElseThrow().responsiblePersonId());
    }

    @Test
    void i1BackdatedTransferRejectedForSingleOwnerExample() {
        // Ví dụ 1 (BM-007 I-1): A sở hữu duy nhất từ 01/01, kỳ chịu phí từ 01/03, transfer 15/02 -> 409
        var ownedA = service.recordOwnership(
                activeUnit.getId(),
                new RecordOwnershipRequest(personA.getId(), new BigDecimal("100.00"),
                        LocalDate.of(2026, 1, 1), null));
        service.assignBillingResponsibility(
                activeUnit.getId(),
                new AssignBillingResponsibilityRequest(
                        personA.getId(), ResponsibilityType.OWNER, ownedA.id(),
                        LocalDate.of(2026, 3, 1), null, null));

        ConflictException ex = assertThrows(
                ConflictException.class,
                () -> service.transferOwnership(
                        activeUnit.getId(),
                        new TransferOwnershipRequest(
                                LocalDate.of(2026, 2, 15),
                                List.of(new TransferOwnershipRequest.NewOwnerShare(
                                        personB.getId(), new BigDecimal("100.00"))),
                                personB.getId(),
                                null)));
        assertEquals(PropertyErrors.INVALID_TRANSFER_DATE, ex.getCode());
    }

    @Test
    void i1BackdatedTransferRejectedForCoOwnerExample() {
        // Ví dụ 2 (BM-007 I-1): A & B đồng sở hữu từ 01/01; B chịu phí [01/01, 01/03), A chịu phí [01/03, null), transfer 15/02 -> 409
        var ownedA = service.recordOwnership(
                activeUnit.getId(),
                new RecordOwnershipRequest(personA.getId(), new BigDecimal("50.00"),
                        LocalDate.of(2026, 1, 1), null));
        var ownedB = service.recordOwnership(
                activeUnit.getId(),
                new RecordOwnershipRequest(personB.getId(), new BigDecimal("50.00"),
                        LocalDate.of(2026, 1, 1), null));
        service.assignBillingResponsibility(
                activeUnit.getId(),
                new AssignBillingResponsibilityRequest(
                        personB.getId(), ResponsibilityType.OWNER, ownedB.id(),
                        LocalDate.of(2026, 1, 1), LocalDate.of(2026, 3, 1), null));
        service.assignBillingResponsibility(
                activeUnit.getId(),
                new AssignBillingResponsibilityRequest(
                        personA.getId(), ResponsibilityType.OWNER, ownedA.id(),
                        LocalDate.of(2026, 3, 1), null, null));

        ConflictException ex = assertThrows(
                ConflictException.class,
                () -> service.transferOwnership(
                        activeUnit.getId(),
                        new TransferOwnershipRequest(
                                LocalDate.of(2026, 2, 15),
                                List.of(new TransferOwnershipRequest.NewOwnerShare(
                                        personC.getId(), new BigDecimal("100.00"))),
                                personC.getId(),
                                null)));
        assertEquals(PropertyErrors.INVALID_TRANSFER_DATE, ex.getCode());
    }

    @Test
    void closingBuildingTenantAndSwitchingCoOwnerRepresentativeWorkWithV8Audit() {
        // 1. Đóng kỳ BUILDING_TENANT không hạn -> mở khóa bán căn cho chủ sở hữu
        var tenant = service.assignBillingResponsibility(
                activeUnit.getId(),
                new AssignBillingResponsibilityRequest(
                        personA.getId(), ResponsibilityType.BUILDING_TENANT, null,
                        LocalDate.of(2026, 1, 1), null, "HD-THUE-2026"));
        var closedTenant = service.closeBillingResponsibility(
                activeUnit.getId(), tenant.id(), new ClosePeriodRequest(LocalDate.of(2026, 4, 1)));
        assertEquals(manager.getId(), closedTenant.closedByAccountId());
        assertNotNull(closedTenant.closedAt());

        var ownedB = service.recordOwnership(
                activeUnit.getId(),
                new RecordOwnershipRequest(personB.getId(), new BigDecimal("50.00"),
                        LocalDate.of(2026, 4, 1), null));
        var ownedC = service.recordOwnership(
                activeUnit.getId(),
                new RecordOwnershipRequest(personC.getId(), new BigDecimal("50.00"),
                        LocalDate.of(2026, 4, 1), null));

        // 2. Đổi đại diện đồng sở hữu từ B sang C bằng API close + assign (BM-007 I-3)
        var repB = service.assignBillingResponsibility(
                activeUnit.getId(),
                new AssignBillingResponsibilityRequest(
                        personB.getId(), ResponsibilityType.OWNER, ownedB.id(),
                        LocalDate.of(2026, 4, 1), null, "BB-B"));
        service.closeBillingResponsibility(
                activeUnit.getId(), repB.id(), new ClosePeriodRequest(LocalDate.of(2026, 5, 1)));
        var repC = service.assignBillingResponsibility(
                activeUnit.getId(),
                new AssignBillingResponsibilityRequest(
                        personC.getId(), ResponsibilityType.OWNER, ownedC.id(),
                        LocalDate.of(2026, 5, 1), null, "BB-C"));
        em.flush();
        em.clear();

        assertEquals(personC.getId(),
                service.findBillingRecipientForMonth(activeUnit.getId(), YearMonth.of(2026, 5))
                        .orElseThrow().responsiblePersonId());
        assertEquals(repC.id(),
                responsibilities.findEffectiveByUnitIdOnDate(activeUnit.getId(), LocalDate.of(2026, 5, 1))
                        .orElseThrow().getId());
    }

    @Test
    void shareTotalValidatedAtTimelineBoundariesOnRealMySql() {
        // [2020, 2022) 50% + [2023, null) 50% -> thêm [2020, null) 50% phải hợp lệ vì không thời điểm nào > 100%
        service.recordOwnership(
                activeUnit.getId(),
                new RecordOwnershipRequest(personA.getId(), new BigDecimal("50.00"),
                        LocalDate.of(2020, 1, 1), LocalDate.of(2022, 1, 1)));
        service.recordOwnership(
                activeUnit.getId(),
                new RecordOwnershipRequest(personB.getId(), new BigDecimal("50.00"),
                        LocalDate.of(2023, 1, 1), null));

        var third = service.recordOwnership(
                activeUnit.getId(),
                new RecordOwnershipRequest(personC.getId(), new BigDecimal("50.00"),
                        LocalDate.of(2020, 1, 1), null));
        assertEquals(new BigDecimal("50.00"), third.sharePercentage());
    }

    @Test
    void v5UniqueOpenResponsibilityConstraintRejectsSecondOpenRecord() {
        var ownedA = service.recordOwnership(
                activeUnit.getId(),
                new RecordOwnershipRequest(personA.getId(), null, LocalDate.of(2026, 1, 1), null));
        responsibilities.saveAndFlush(new BillingResponsibilityEntity(
                activeUnit.getId(), personA.getId(), ResponsibilityType.OWNER, ownedA.id(),
                LocalDate.of(2026, 1, 1), null, null, manager.getId(), Instant.now()));

        DataIntegrityViolationException uniqueOpen = assertThrows(
                DataIntegrityViolationException.class,
                () -> responsibilities.saveAndFlush(new BillingResponsibilityEntity(
                        activeUnit.getId(), personA.getId(), ResponsibilityType.OWNER, ownedA.id(),
                        LocalDate.of(2026, 2, 1), null, null, manager.getId(), Instant.now())));
        assertTrue(uniqueOpen.getMostSpecificCause().getMessage().contains("uq_responsibility_active_unit"));
    }

    @Test
    void v5CompositeForeignKeyRejectsMismatchedOwnershipOwner() {
        var ownedA = service.recordOwnership(
                activeUnit.getId(),
                new RecordOwnershipRequest(personA.getId(), null, LocalDate.of(2026, 1, 1), null));

        DataIntegrityViolationException compositeFk = assertThrows(
                DataIntegrityViolationException.class,
                () -> responsibilities.saveAndFlush(new BillingResponsibilityEntity(
                        activeUnit.getId(), personB.getId(), ResponsibilityType.OWNER, ownedA.id(),
                        LocalDate.of(2025, 1, 1), LocalDate.of(2026, 1, 1),
                        null, manager.getId(), Instant.now())));
        assertTrue(compositeFk.getMostSpecificCause().getMessage().contains("fk_responsibility_ownership"));
    }

    private UnitEntity newActiveUnit(String code) {
        UnitEntity unit = new UnitEntity(code, (short) 2, UnitType.APARTMENT,
                new BigDecimal("80.00"), manager.getId(), Instant.parse("2026-01-01T00:00:00Z"));
        unit.activate(Instant.parse("2026-01-01T00:00:00Z"));
        return units.saveAndFlush(unit);
    }
}

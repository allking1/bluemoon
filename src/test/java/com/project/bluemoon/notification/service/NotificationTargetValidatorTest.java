package com.project.bluemoon.notification.service;

import com.project.bluemoon.notification.entity.NotificationTargetType;
import com.project.bluemoon.notification.entity.NotificationUnitAudience;
import com.project.bluemoon.notification.service.NotificationTargetValidator.NormalizedTarget;
import com.project.bluemoon.shared.exception.BusinessException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class NotificationTargetValidatorTest {

    @Test
    @DisplayName("Chuẩn hóa thành công ALL_ACTIVE_ACCOUNTS, BY_ROLE, BY_FLOOR, BY_UNIT, BY_HOUSEHOLD, SPECIFIC_ACCOUNTS")
    void validateAndNormalize_validInputs_succeeds() {
        NormalizedTarget all = NotificationTargetValidator.validateAndNormalize(
                NotificationTargetType.ALL_ACTIVE_ACCOUNTS, null, List.of(), " ", null);
        assertNull(all.unitAudience());
        assertEquals(List.of(), all.targetValues());
        assertNull(all.referenceType());

        NormalizedTarget byRole = NotificationTargetValidator.validateAndNormalize(
                NotificationTargetType.BY_ROLE, null,
                List.of(" role_user ", "MANAGER", "user"), "INVOICE", 10L);
        assertEquals(List.of("USER", "MANAGER"), byRole.targetValues());
        assertEquals("INVOICE", byRole.referenceType());

        NormalizedTarget byFloor = NotificationTargetValidator.validateAndNormalize(
                NotificationTargetType.BY_FLOOR, null, List.of(" -5 ", "200", "5", "5"), null, null);
        assertEquals(NotificationUnitAudience.ALL_RELATED, byFloor.unitAudience());
        assertEquals(List.of("-5", "200", "5"), byFloor.targetValues());

        NormalizedTarget byUnit = NotificationTargetValidator.validateAndNormalize(
                NotificationTargetType.BY_UNIT, NotificationUnitAudience.RESIDENTS_ONLY,
                List.of("10", "20", "10"), null, null);
        assertEquals(NotificationUnitAudience.RESIDENTS_ONLY, byUnit.unitAudience());
        assertEquals(List.of("10", "20"), byUnit.targetValues());

        NormalizedTarget byHousehold = NotificationTargetValidator.validateAndNormalize(
                NotificationTargetType.BY_HOUSEHOLD, null, List.of("7"), null, null);
        assertNull(byHousehold.unitAudience());
        assertEquals(List.of("7"), byHousehold.targetValues());

        NormalizedTarget specific = NotificationTargetValidator.validateAndNormalize(
                NotificationTargetType.SPECIFIC_ACCOUNTS, null, List.of("99"), null, null);
        assertEquals(List.of("99"), specific.targetValues());
    }

    @Test
    @DisplayName("Từ chối tham số đích sai với INVALID_TARGET_SPEC")
    void validateAndNormalize_invalidInputs_throwsBusinessException() {
        assertInvalidSpec(() -> NotificationTargetValidator.validateAndNormalize(
                NotificationTargetType.ALL_ACTIVE_ACCOUNTS, null, List.of("1"), null, null));

        assertInvalidSpec(() -> NotificationTargetValidator.validateAndNormalize(
                NotificationTargetType.ALL_ACTIVE_ACCOUNTS, NotificationUnitAudience.ALL_RELATED, List.of(), null, null));

        assertInvalidSpec(() -> NotificationTargetValidator.validateAndNormalize(
                NotificationTargetType.BY_ROLE, null, List.of(), null, null));

        assertInvalidSpec(() -> NotificationTargetValidator.validateAndNormalize(
                NotificationTargetType.BY_ROLE, null, List.of("SUPER_ADMIN"), null, null));

        assertInvalidSpec(() -> NotificationTargetValidator.validateAndNormalize(
                NotificationTargetType.BY_FLOOR, null, List.of("-6"), null, null));

        assertInvalidSpec(() -> NotificationTargetValidator.validateAndNormalize(
                NotificationTargetType.BY_FLOOR, null, List.of("201"), null, null));

        assertInvalidSpec(() -> NotificationTargetValidator.validateAndNormalize(
                NotificationTargetType.BY_FLOOR, null, List.of("abc"), null, null));

        assertInvalidSpec(() -> NotificationTargetValidator.validateAndNormalize(
                NotificationTargetType.BY_UNIT, null, List.of("0"), null, null));

        assertInvalidSpec(() -> NotificationTargetValidator.validateAndNormalize(
                NotificationTargetType.BY_HOUSEHOLD, NotificationUnitAudience.ALL_RELATED, List.of("1"), null, null));

        assertInvalidSpec(() -> NotificationTargetValidator.validateAndNormalize(
                NotificationTargetType.SPECIFIC_ACCOUNTS, null, Arrays.asList("1", " "), null, null));

        assertInvalidSpec(() -> NotificationTargetValidator.validateAndNormalize(
                NotificationTargetType.ALL_ACTIVE_ACCOUNTS, null, null, "   ", 12L));
    }

    private static void assertInvalidSpec(Runnable action) {
        BusinessException ex = assertThrows(BusinessException.class, action::run);
        assertEquals(NotificationErrors.INVALID_TARGET_SPEC, ex.getCode());
    }
}

package com.project.bluemoon.collection.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class VietQrPayloadBuilderTest {

    @Test
    void buildsValidEmvCoVietQrPayloadWithCorrectCrc16() {
        String payload = VietQrPayloadBuilder.build(
                "970422", "0123456789", new BigDecimal("1250000"), "BM2612AB34CD");

        assertTrue(payload.startsWith("000201010212"));
        assertTrue(payload.contains("A000000727"));
        assertTrue(payload.contains("QRIBFTTA"));
        assertTrue(payload.contains("970422"));
        assertTrue(payload.contains("0123456789"));
        assertTrue(payload.contains("5303704"));
        assertTrue(payload.contains("54071250000"));
        assertTrue(payload.contains("5802VN"));
        assertTrue(payload.contains("0812BM2612AB34CD"));

        String withoutCrc = payload.substring(0, payload.length() - 4);
        String crc = payload.substring(payload.length() - 4);
        assertTrue(withoutCrc.endsWith("6304"));
        assertEquals(VietQrPayloadBuilder.crc16CcittFalse(withoutCrc), crc);
    }

    @Test
    void normalizesVietnameseTransferContentToSafeAscii() {
        String normalized = VietQrPayloadBuilder.normalizeTransferContent(
                "Đóng phí căn A-0201 tháng 12/2026!!");
        assertEquals("Dong phi can A-0201 thang 12 2026", normalized);

        String payload = VietQrPayloadBuilder.build(
                "970436", "1234567890", new BigDecimal("500000"), normalized);
        assertTrue(payload.contains("970436"));
        assertTrue(payload.contains("Dong phi can A-0201 thang 12 2026"));
    }

    @Test
    void rejectsInvalidInputs() {
        assertThrows(IllegalArgumentException.class, () ->
                VietQrPayloadBuilder.build("123", "0123456789", new BigDecimal("1000"), "BM1"));
        assertThrows(IllegalArgumentException.class, () ->
                VietQrPayloadBuilder.build("970422", "", new BigDecimal("1000"), "BM1"));
        assertThrows(IllegalArgumentException.class, () ->
                VietQrPayloadBuilder.build("970422", "0123456789", BigDecimal.ZERO, "BM1"));
        assertThrows(IllegalArgumentException.class, () ->
                VietQrPayloadBuilder.build("970422", "0123456789", new BigDecimal("1000"), " "));
    }
}

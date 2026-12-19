package com.project.bluemoon.collection.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.Locale;

/**
 * Bộ sinh chuỗi VietQR theo chuẩn NAPAS EMVCo (CRC-16/CCITT-FALSE), tự tính nội bộ 100%,
 * không gọi API bên thứ ba và chạy được cả trên mạng LAN offline.
 */
public final class VietQrPayloadBuilder {
    private static final String NAPAS_AID = "A000000727";
    private static final String SERVICE_ACCOUNT_TRANSFER = "QRIBFTTA";
    private static final String CURRENCY_VND = "704";
    private static final String COUNTRY_VN = "VN";
    private static final int MAX_TRANSFER_CONTENT_LEN = 60;

    private VietQrPayloadBuilder() {}

    /**
     * Chuẩn hóa nội dung chuyển khoản về ASCII an toàn cho ngân hàng & EMVCo tag 62/08
     * (bỏ dấu tiếng Việt, thay đ/Đ -> d/D, loại ký tự đặc biệt ngoài [A-Za-z0-9 _.-], tối đa 60 ký tự).
     */
    public static String normalizeTransferContent(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String replaced = raw.replace('đ', 'd').replace('Đ', 'D');
        String decomposed = Normalizer.normalize(replaced, Normalizer.Form.NFD);
        String ascii = decomposed
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
                .replaceAll("[^A-Za-z0-9 _.-]", " ")
                .replaceAll("\\s+", " ")
                .trim();
        if (ascii.length() > MAX_TRANSFER_CONTENT_LEN) {
            ascii = ascii.substring(0, MAX_TRANSFER_CONTENT_LEN).trim();
        }
        return ascii;
    }

    public static String build(
            String bankBin, String accountNo, BigDecimal amountVnd, String transferContent) {
        if (bankBin == null || !bankBin.trim().matches("^\\d{6,10}$")) {
            throw new IllegalArgumentException("bankBin must be 6..10 digits");
        }
        if (accountNo == null || accountNo.trim().isEmpty()) {
            throw new IllegalArgumentException("accountNo must not be blank");
        }
        if (amountVnd == null || amountVnd.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("amountVnd must be strictly positive");
        }
        String normalizedContent = normalizeTransferContent(transferContent);
        if (normalizedContent.isEmpty()) {
            throw new IllegalArgumentException("transferContent must not be blank");
        }

        String normalizedBin = bankBin.trim();
        String normalizedAccount = accountNo.trim();
        String normalizedAmount = amountVnd.setScale(0, RoundingMode.UNNECESSARY).toPlainString();

        String beneficiary = tlv("00", normalizedBin) + tlv("01", normalizedAccount);
        String merchantAccount =
                tlv("00", NAPAS_AID) + tlv("01", beneficiary) + tlv("02", SERVICE_ACCOUNT_TRANSFER);
        String additionalData = tlv("08", normalizedContent);

        String body = tlv("00", "01")
                + tlv("01", "12")
                + tlv("38", merchantAccount)
                + tlv("53", CURRENCY_VND)
                + tlv("54", normalizedAmount)
                + tlv("58", COUNTRY_VN)
                + tlv("62", additionalData)
                + "6304";

        return body + crc16CcittFalse(body);
    }

    static String tlv(String id, String value) {
        int byteLen = value.getBytes(StandardCharsets.UTF_8).length;
        if (byteLen > 99) {
            throw new IllegalArgumentException("TLV field " + id + " exceeds 99 bytes");
        }
        return id + String.format(Locale.ROOT, "%02d", byteLen) + value;
    }

    static String crc16CcittFalse(String input) {
        int crc = 0xFFFF;
        for (byte b : input.getBytes(StandardCharsets.UTF_8)) {
            crc ^= (b & 0xFF) << 8;
            for (int bit = 0; bit < 8; bit++) {
                if ((crc & 0x8000) != 0) {
                    crc = ((crc << 1) ^ 0x1021) & 0xFFFF;
                } else {
                    crc = (crc << 1) & 0xFFFF;
                }
            }
        }
        return String.format(Locale.ROOT, "%04X", crc & 0xFFFF);
    }
}

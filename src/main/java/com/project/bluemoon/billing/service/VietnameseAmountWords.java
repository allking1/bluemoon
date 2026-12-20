package com.project.bluemoon.billing.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * Chuyển đổi số tiền VND (số nguyên không âm) sang chữ tiếng Việt chuẩn kế toán.
 */
final class VietnameseAmountWords {
    private static final String[] DIGITS = {
        "không", "một", "hai", "ba", "bốn", "năm", "sáu", "bảy", "tám", "chín"
    };
    private static final String[] SUB_UNITS = {"", " nghìn", " triệu"};

    private VietnameseAmountWords() {}

    static String toVietnamese(BigDecimal amount) {
        if (amount == null) {
            return "Không đồng";
        }
        long value = amount.setScale(0, RoundingMode.HALF_UP).longValueExact();
        if (value <= 0) {
            return "Không đồng";
        }

        List<Integer> groups = new ArrayList<>();
        while (value > 0) {
            groups.add((int) (value % 1000));
            value /= 1000;
        }

        StringBuilder sb = new StringBuilder();
        boolean hasHigherGroup = false;
        boolean chunkHasNonZero = false;
        for (int i = groups.size() - 1; i >= 0; i--) {
            int group = groups.get(i);
            if (group > 0) {
                String text = readThreeDigits(group, hasHigherGroup);
                if (!sb.isEmpty()) {
                    sb.append(' ');
                }
                sb.append(text);
                sb.append(SUB_UNITS[i % 3]);
                hasHigherGroup = true;
                chunkHasNonZero = true;
            }
            if (i > 0 && i % 3 == 0 && chunkHasNonZero) {
                sb.append(" tỷ".repeat(i / 3));
                chunkHasNonZero = false;
            }
        }

        String raw = sb.append(" đồng").toString().trim();
        return Character.toUpperCase(raw.charAt(0)) + raw.substring(1);
    }

    private static String readThreeDigits(int number, boolean readZeroHundred) {
        int hundreds = number / 100;
        int tens = (number % 100) / 10;
        int ones = number % 10;
        StringBuilder sb = new StringBuilder();

        if (hundreds > 0 || readZeroHundred) {
            sb.append(DIGITS[hundreds]).append(" trăm");
        }

        if (tens == 0) {
            if (ones > 0) {
                if (!sb.isEmpty()) {
                    sb.append(" lẻ ");
                }
                sb.append(DIGITS[ones]);
            }
            return sb.toString();
        }

        if (!sb.isEmpty()) {
            sb.append(' ');
        }
        if (tens == 1) {
            sb.append("mười");
        } else {
            sb.append(DIGITS[tens]).append(" mươi");
        }

        if (ones == 0) {
            return sb.toString();
        }
        sb.append(' ');
        if (ones == 1 && tens >= 2) {
            sb.append("mốt");
        } else if (ones == 4 && tens >= 2) {
            sb.append("tư");
        } else if (ones == 5) {
            sb.append("lăm");
        } else {
            sb.append(DIGITS[ones]);
        }
        return sb.toString();
    }
}

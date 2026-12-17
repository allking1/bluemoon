package com.project.bluemoon.contribution.service;

import java.sql.SQLException;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.hibernate.exception.ConstraintViolationException;

final class ContributionConstraintMatcher {

    static final String CAMPAIGN_CODE_CONSTRAINT = "uq_campaign_code";

    private static final int MYSQL_DUPLICATE_ENTRY_ERROR_CODE = 1062;
    private static final Pattern MYSQL_FOR_KEY_PATTERN = Pattern.compile(
            ".*\\sfor\\s+key\\s+(['\"`])([^'\"`]+)\\1\\s*$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private ContributionConstraintMatcher() {
    }

    static boolean isCampaignCodeUniqueViolation(Throwable error) {
        return isUniqueConstraintViolation(error, CAMPAIGN_CODE_CONSTRAINT);
    }

    static boolean isUniqueConstraintViolation(Throwable error, String... constraintNames) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException violation) {
                if (!isUniqueOrUnsetSqlError(violation.getSQLException())) {
                    return false;
                }
                String constraintName = violation.getConstraintName();
                if (constraintName != null && !constraintName.isBlank()) {
                    return matchesExactConstraintName(constraintName, constraintNames);
                }
                if (violation.getSQLException() != null) {
                    return matchesMySqlDuplicateKey(violation.getSQLException(), constraintNames);
                }
                continue;
            }
            if (cause instanceof SQLException sql) {
                return matchesMySqlDuplicateKey(sql, constraintNames);
            }
        }
        return false;
    }

    private static boolean matchesMySqlDuplicateKey(SQLException sql, String... constraintNames) {
        if (sql.getErrorCode() != MYSQL_DUPLICATE_ENTRY_ERROR_CODE) {
            return false;
        }
        String keyName = extractMySqlDuplicateKeyName(sql.getMessage());
        return keyName != null && matchesExactConstraintName(keyName, constraintNames);
    }

    private static String extractMySqlDuplicateKeyName(String message) {
        if (message == null || message.isBlank()) {
            return null;
        }
        Matcher matcher = MYSQL_FOR_KEY_PATTERN.matcher(message);
        if (!matcher.matches()) {
            return null;
        }
        return matcher.group(2);
    }

    private static boolean isUniqueOrUnsetSqlError(SQLException sql) {
        return sql == null || sql.getErrorCode() == 0 || sql.getErrorCode() == MYSQL_DUPLICATE_ENTRY_ERROR_CODE;
    }

    private static boolean matchesExactConstraintName(String rawName, String... constraintNames) {
        if (rawName == null || rawName.isBlank() || constraintNames == null || constraintNames.length == 0) {
            return false;
        }
        String[] rawSegments = rawName.trim().split("\\.", -1);
        if (rawSegments.length < 1 || rawSegments.length > 3) {
            return false;
        }
        String[] segments = new String[rawSegments.length];
        for (int i = 0; i < rawSegments.length; i++) {
            String unquoted = unwrapMatchingQuotes(rawSegments[i].trim());
            if (!isValidIdentifier(unquoted)) {
                return false;
            }
            segments[i] = unquoted;
        }
        String keyName = segments[segments.length - 1];
        for (String expected : constraintNames) {
            if (expected != null && keyName.equalsIgnoreCase(expected)) {
                return true;
            }
        }
        return false;
    }

    private static String unwrapMatchingQuotes(String value) {
        if (value.length() >= 2) {
            char first = value.charAt(0);
            char last = value.charAt(value.length() - 1);
            if ((first == '`' || first == '\'' || first == '"') && first == last) {
                return value.substring(1, value.length() - 1);
            }
        }
        return value;
    }

    private static boolean isValidIdentifier(String value) {
        if (value.isEmpty()) {
            return false;
        }
        String lower = value.toLowerCase(Locale.ROOT);
        for (int i = 0; i < lower.length(); i++) {
            char ch = lower.charAt(i);
            boolean valid = (ch >= 'a' && ch <= 'z')
                    || (ch >= '0' && ch <= '9')
                    || ch == '_'
                    || ch == '-';
            if (!valid) {
                return false;
            }
        }
        return true;
    }
}

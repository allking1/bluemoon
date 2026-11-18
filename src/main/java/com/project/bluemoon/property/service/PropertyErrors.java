package com.project.bluemoon.property.service;

final class PropertyErrors {
    static final String INVALID_PAGE = "INVALID_PAGE";
    static final String UNIT_CODE_INVALID = "UNIT_CODE_INVALID";
    static final String UNIT_CODE_ALREADY_EXISTS = "UNIT_CODE_ALREADY_EXISTS";
    static final String UNIT_CANNOT_ACTIVATE = "UNIT_CANNOT_ACTIVATE";
    static final String ACTIVE_UNIT_FIELDS_IMMUTABLE = "ACTIVE_UNIT_FIELDS_IMMUTABLE";
    static final String ONLY_DRAFT_UNIT_CAN_BE_DELETED = "ONLY_DRAFT_UNIT_CAN_BE_DELETED";
    static final String UNIT_IN_USE = "UNIT_IN_USE";
    static final String UNIT_VERSION_CONFLICT = "UNIT_VERSION_CONFLICT";
    static final String UNIT_CONSTRAINT = "UNIT_CONSTRAINT";

    private PropertyErrors() {}
}
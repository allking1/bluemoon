package com.project.bluemoon.property.repository;
import com.project.bluemoon.property.entity.UnitStatus;
import com.project.bluemoon.property.entity.UnitType;


public record UnitSearchCriteria(
    String unitCode,
    Short floorNumber,
    UnitType unitType,
    UnitStatus status
) {}

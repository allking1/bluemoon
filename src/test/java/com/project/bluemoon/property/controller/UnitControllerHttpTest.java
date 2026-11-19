package com.project.bluemoon.property.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.project.bluemoon.property.dto.request.SaveDraftUnitRequest;
import com.project.bluemoon.property.dto.request.UpdateUnitRequest;
import com.project.bluemoon.property.dto.response.PageResponse;
import com.project.bluemoon.property.dto.response.UnitResponse;
import com.project.bluemoon.property.entity.UnitStatus;
import com.project.bluemoon.property.entity.UnitType;
import com.project.bluemoon.property.repository.UnitSearchCriteria;
import com.project.bluemoon.property.service.UnitService;
import com.project.bluemoon.shared.exception.ConflictException;
import com.project.bluemoon.shared.exception.GlobalExceptionHandler;
import com.project.bluemoon.shared.exception.ResourceNotFoundException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

class UnitControllerHttpTest {
    private final UnitService service = mock(UnitService.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();
        mvc = MockMvcBuilders.standaloneSetup(new UnitController(service))
                .setValidator(validator)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void createReturnsLocationAndResponse() throws Exception {
        UnitResponse response = new UnitResponse(
                7L, "A-101", (short) 1, UnitType.APARTMENT,
                new BigDecimal("75.50"), UnitStatus.DRAFT, null, null, 0L);
        when(service.create(any(SaveDraftUnitRequest.class))).thenReturn(response);

        mvc.perform(post("/api/v1/units")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"unitCode\":\"A-101\",\"floorNumber\":1,\"unitType\":\"APARTMENT\",\"billableAreaM2\":75.50}"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/v1/units/7"))
                .andExpect(jsonPath("$.unitCode").value("A-101"))
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.createdByAccountId").doesNotExist());
    }

    @Test
    void invalidBodyOrCodeWithInternalSpaceReturnsBadRequestBeforeService() throws Exception {
        mvc.perform(post("/api/v1/units")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"unitCode\":\"   \",\"floorNumber\":1,\"unitType\":\"APARTMENT\",\"billableAreaM2\":0}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/units")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"unitCode\":\"A 101\",\"floorNumber\":1,\"unitType\":\"APARTMENT\",\"billableAreaM2\":75.50}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/units")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"unitCode\":\"A-101\",\"floorNumber\":-10,\"unitType\":\"APARTMENT\",\"billableAreaM2\":75.50}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @Test
    void putRequiresVersionField() throws Exception {
        mvc.perform(put("/api/v1/units/7")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"unitCode\":\"A-101\",\"floorNumber\":1,\"unitType\":\"APARTMENT\",\"billableAreaM2\":75.50}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @Test
    void missingUnitMapsToNotFoundProblem() throws Exception {
        when(service.get(99L)).thenThrow(new ResourceNotFoundException("Unit", "id", 99L));
        mvc.perform(get("/api/v1/units/99"))
                .andExpect(status().isNotFound());
    }

    @Test
    void conflictExceptionMapsToConflictProblem() throws Exception {
        when(service.activate(7L))
                .thenThrow(new ConflictException("UNIT_CANNOT_ACTIVATE", "Draft unit with area required"));
        mvc.perform(post("/api/v1/units/7/activate"))
                .andExpect(status().isConflict());
    }

    @Test
    void getReturnsUnitResponse() throws Exception {
        when(service.get(7L)).thenReturn(response(UnitStatus.DRAFT));
        mvc.perform(get("/api/v1/units/7"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(7))
                .andExpect(jsonPath("$.unitCode").value("A-101"));
    }

    @Test
    void searchReturnsPageShapeWithFilterParams() throws Exception {
        var expectedCriteria = new UnitSearchCriteria(
                "A-1", (short) 1, UnitType.APARTMENT, UnitStatus.ACTIVE);
        when(service.search(eq(expectedCriteria), eq(0), eq(1)))
                .thenReturn(new PageResponse<>(
                        List.of(response(UnitStatus.ACTIVE)), 0, 1, 1L, 1));

        mvc.perform(get("/api/v1/units")
                        .param("unitCode", "A-1")
                        .param("floorNumber", "1")
                        .param("unitType", "APARTMENT")
                        .param("status", "ACTIVE")
                        .param("page", "0")
                        .param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].id").value(7))
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void putUnitReturnsUpdatedUnit() throws Exception {
        when(service.update(eq(7L), any(UpdateUnitRequest.class)))
                .thenReturn(response(UnitStatus.DRAFT));
        mvc.perform(put("/api/v1/units/7")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"unitCode\":\"A-101\",\"floorNumber\":1,\"unitType\":\"APARTMENT\",\"billableAreaM2\":75.50,\"version\":0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DRAFT"));
    }

    @Test
    void deleteUnitReturnsNoContent() throws Exception {
        mvc.perform(delete("/api/v1/units/7"))
                .andExpect(status().isNoContent());
        verify(service).deleteDraft(7L);
    }

    @Test
    void activateReturnsActiveUnit() throws Exception {
        when(service.activate(7L)).thenReturn(response(UnitStatus.ACTIVE));
        mvc.perform(post("/api/v1/units/7/activate"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));
    }

    private static UnitResponse response(UnitStatus status) {
        Instant activatedAt = status == UnitStatus.ACTIVE
                ? Instant.parse("2026-10-30T00:00:00Z")
                : null;
        return new UnitResponse(
                7L, "A-101", (short) 1, UnitType.APARTMENT,
                new BigDecimal("75.50"), status, activatedAt,
                Instant.parse("2026-10-29T00:00:00Z"), 0L);
    }
}

package com.project.bluemoon.property.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.project.bluemoon.property.service.PropertyErrors;
import com.project.bluemoon.property.service.UnitOwnershipService;
import com.project.bluemoon.property.service.UnitService;
import com.project.bluemoon.shared.exception.BusinessException;
import com.project.bluemoon.shared.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

class PropertyBadRequestHttpTest {
    private final UnitService unitService = mock(UnitService.class);
    private final UnitOwnershipService ownershipService = mock(UnitOwnershipService.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();
        mvc = MockMvcBuilders.standaloneSetup(
                        new UnitController(unitService),
                        new UnitOwnershipController(ownershipService))
                .setValidator(validator)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void malformedJsonAndInvalidEnumReturnBadRequestWithInvalidRequestBodyCode() throws Exception {
        mvc.perform(post("/api/v1/units")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{invalid-json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST_BODY"));

        mvc.perform(post("/api/v1/units")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"unitCode\":\"A-101\",\"floorNumber\":40000,\"unitType\":\"APARTMENT\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST_BODY"));

        mvc.perform(post("/api/v1/units")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"unitCode\":\"A-101\",\"floorNumber\":1,\"unitType\":\"VILLA\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST_BODY"));
    }

    @Test
    void typeMismatchInPathOrQueryReturnsBadRequestWithTypeMismatchCode() throws Exception {
        mvc.perform(get("/api/v1/units/abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TYPE_MISMATCH"));

        mvc.perform(get("/api/v1/units").param("unitType", "VILLA"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TYPE_MISMATCH"));

        mvc.perform(get("/api/v1/units/1/ownerships").param("effectiveOn", "not-a-date"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TYPE_MISMATCH"));
    }

    @Test
    void beanValidationReturnsBadRequestWithValidationFailedCode() throws Exception {
        mvc.perform(post("/api/v1/units")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"unitCode\":\"A 101\",\"floorNumber\":1,\"unitType\":\"APARTMENT\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void businessExceptionsIncludeStableCodeAndErrorCode() throws Exception {
        when(unitService.search(any(), eq(-1), eq(20)))
                .thenThrow(new BusinessException(PropertyErrors.INVALID_PAGE, "Page or size is invalid"));
        mvc.perform(get("/api/v1/units").param("page", "-1").param("size", "20"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(PropertyErrors.INVALID_PAGE))
                .andExpect(jsonPath("$.errorCode").value(PropertyErrors.INVALID_PAGE));
    }
}

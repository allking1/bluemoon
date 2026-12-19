package com.project.bluemoon.billing.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.project.bluemoon.billing.dto.request.CreateFeeTypeRequest;
import com.project.bluemoon.billing.dto.response.FeeTypeResponse;
import com.project.bluemoon.billing.entity.CalculationMethod;
import com.project.bluemoon.billing.service.BillingErrors;
import com.project.bluemoon.billing.service.FeePolicyService;
import com.project.bluemoon.shared.exception.BusinessException;
import com.project.bluemoon.shared.exception.ConflictException;
import com.project.bluemoon.shared.exception.GlobalExceptionHandler;
import com.project.bluemoon.shared.exception.ResourceNotFoundException;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

class FeeTypeControllerHttpTest {
    private final FeePolicyService service = mock(FeePolicyService.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();
        mvc = MockMvcBuilders.standaloneSetup(new FeeTypeController(service))
                .setValidator(validator)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void createFeeTypeReturnsCreatedWithLocationAndBody() throws Exception {
        FeeTypeResponse response = new FeeTypeResponse(
                7L,
                "MGMT_FEE",
                "Phí quản lý",
                CalculationMethod.AREA_RATE,
                "m2",
                true,
                true,
                Instant.parse("2026-12-01T00:00:00Z"),
                0L, com.project.bluemoon.billing.entity.QuantitySource.MANUAL);
        when(service.createFeeType(any(CreateFeeTypeRequest.class))).thenReturn(response);

        mvc.perform(post("/api/v1/fee-types")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "feeCode": "MGMT_FEE",
                                  "feeName": "Phí quản lý",
                                  "calculationMethod": "AREA_RATE",
                                  "unitOfMeasure": "m2",
                                  "mandatory": true,
                                  "active": true
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/v1/fee-types/7"))
                .andExpect(jsonPath("$.feeCode").value("MGMT_FEE"))
                .andExpect(jsonPath("$.version").value(0));
    }

    @Test
    void invalidPayloadAndMissingVersionReturnBadRequestBeforeService() throws Exception {
        mvc.perform(post("/api/v1/fee-types")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"feeCode\":\"   \",\"feeName\":\"\"}"))
                .andExpect(status().isBadRequest());

        mvc.perform(put("/api/v1/fee-types/7")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "feeName": "Phí quản lý",
                                  "calculationMethod": "AREA_RATE",
                                  "unitOfMeasure": "m2",
                                  "mandatory": true,
                                  "active": true
                                }
                                """))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(service);
    }

    @Test
    void serviceExceptionsMapToStandardProblemDetailStatuses() throws Exception {
        when(service.getFeeType(99L)).thenThrow(new ResourceNotFoundException("FeeType", "id", 99L));
        mvc.perform(get("/api/v1/fee-types/99"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));

        when(service.createFeeType(any(CreateFeeTypeRequest.class)))
                .thenThrow(new ConflictException(BillingErrors.FEE_CODE_EXISTS, "Duplicate fee code"));
        mvc.perform(post("/api/v1/fee-types")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "feeCode": "MGMT_FEE",
                                  "feeName": "Phí quản lý",
                                  "calculationMethod": "AREA_RATE",
                                  "unitOfMeasure": "m2",
                                  "mandatory": true,
                                  "active": true
                                }
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value(BillingErrors.FEE_CODE_EXISTS));

        when(service.listFeeTypes(null, null, null, null, -1, 20))
                .thenThrow(new BusinessException(BillingErrors.INVALID_PAGE, "Invalid page"));
        mvc.perform(get("/api/v1/fee-types").param("page", "-1"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(BillingErrors.INVALID_PAGE));
    }
}

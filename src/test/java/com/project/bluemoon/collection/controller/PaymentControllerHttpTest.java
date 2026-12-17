package com.project.bluemoon.collection.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.project.bluemoon.collection.dto.request.RecordPaymentRequest;
import com.project.bluemoon.collection.dto.response.PaymentResponse;
import com.project.bluemoon.collection.dto.response.ReceiptResponse;
import com.project.bluemoon.collection.entity.PaymentMethod;
import com.project.bluemoon.collection.entity.PaymentStatus;
import com.project.bluemoon.collection.entity.ReceiptPurposeType;
import com.project.bluemoon.collection.service.CollectionErrors;
import com.project.bluemoon.collection.service.PaymentService;
import com.project.bluemoon.shared.exception.BusinessException;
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

class PaymentControllerHttpTest {
    private final PaymentService service = mock(PaymentService.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();
        mvc = MockMvcBuilders.standaloneSetup(new PaymentController(service))
                .setValidator(validator)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void recordPaymentReturnsCreatedOrOkOnIdempotentReplay() throws Exception {
        PaymentResponse dto = new PaymentResponse(
                12L,
                "PAY-20261202-AAAABBBB",
                501L,
                "Nguyen Van A",
                new BigDecimal("200000"),
                PaymentMethod.CASH,
                null,
                Instant.parse("2026-12-02T01:00:00Z"),
                9L,
                Instant.parse("2026-12-02T01:00:00Z"),
                PaymentStatus.POSTED,
                "key-1",
                null,
                null,
                null,
                0L,
                List.of(new ReceiptResponse(
                        101L, "RCP-20261202-11112222", ReceiptPurposeType.FEE,
                        44L, null, null, new BigDecimal("200000"))));

        String body = """
                {
                  "payerPersonId": 501,
                  "totalAmount": 200000,
                  "paymentMethod": "CASH",
                  "receipts": [
                    { "purposeType": "FEE", "invoiceLineId": 44, "amount": 200000 }
                  ]
                }
                """;

        when(service.recordPayment(eq("key-1"), any(RecordPaymentRequest.class)))
                .thenReturn(new PaymentService.RecordOutcome(dto, true))
                .thenReturn(new PaymentService.RecordOutcome(dto, false));

        mvc.perform(post("/api/v1/payments")
                        .header("Idempotency-Key", "key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/v1/payments/12"))
                .andExpect(jsonPath("$.paymentNumber").value("PAY-20261202-AAAABBBB"));

        mvc.perform(post("/api/v1/payments")
                        .header("Idempotency-Key", "key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(12));
    }

    @Test
    void invalidRequestBodyReturnsBadRequestBeforeService() throws Exception {
        mvc.perform(post("/api/v1/payments")
                        .header("Idempotency-Key", "key-2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"totalAmount\":0,\"paymentMethod\":\"CASH\",\"receipts\":[]}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @Test
    void exceptionsMapToStandardProblemDetailStatuses() throws Exception {
        when(service.get(99L)).thenThrow(new ResourceNotFoundException("Payment", "id", 99L));
        mvc.perform(get("/api/v1/payments/99"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));

        when(service.recordPayment(eq("key-conflict"), any(RecordPaymentRequest.class)))
                .thenThrow(new ConflictException(
                        CollectionErrors.IDEMPOTENCY_KEY_CONFLICT, "Idempotency mismatch"));
        mvc.perform(post("/api/v1/payments")
                        .header("Idempotency-Key", "key-conflict")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "payerName": "Guest",
                                  "totalAmount": 100000,
                                  "paymentMethod": "CASH",
                                  "receipts": [
                                    { "purposeType": "FEE", "invoiceLineId": 44, "amount": 100000 }
                                  ]
                                }
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value(CollectionErrors.IDEMPOTENCY_KEY_CONFLICT));

        when(service.recordPayment(eq("bad"), any(RecordPaymentRequest.class)))
                .thenThrow(new BusinessException(
                        CollectionErrors.INVALID_IDEMPOTENCY_KEY, "Invalid key"));
        mvc.perform(post("/api/v1/payments")
                        .header("Idempotency-Key", "bad")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "payerName": "Guest",
                                  "totalAmount": 100000,
                                  "paymentMethod": "CASH",
                                  "receipts": [
                                    { "purposeType": "FEE", "invoiceLineId": 44, "amount": 100000 }
                                  ]
                                }
                                """))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(CollectionErrors.INVALID_IDEMPOTENCY_KEY));
    }
}

package com.project.bluemoon.billing.controller;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.project.bluemoon.billing.dto.response.InvoiceLineResponse;
import com.project.bluemoon.billing.dto.response.InvoiceResponse;
import com.project.bluemoon.billing.dto.response.InvoiceSummaryResponse;
import com.project.bluemoon.billing.entity.CalculationMethod;
import com.project.bluemoon.billing.entity.InvoicePaymentStatus;
import com.project.bluemoon.billing.entity.InvoiceStatus;
import com.project.bluemoon.billing.service.InvoiceExcelExporter;
import com.project.bluemoon.billing.service.InvoiceService;
import com.project.bluemoon.property.api.UnitType;
import com.project.bluemoon.shared.exception.GlobalExceptionHandler;
import com.project.bluemoon.shared.exception.ResourceNotFoundException;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class InvoiceExportControllerHttpTest {
    private static final String EXCEL_MIME =
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

    private final InvoiceService service = mock(InvoiceService.class);
    private final InvoiceExcelExporter exporter =
            new InvoiceExcelExporter(Clock.fixed(Instant.parse("2026-05-10T02:00:00Z"), ZoneOffset.UTC));
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new InvoiceController(service, exporter))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void exportSingleInvoiceReturnsValidExcelAttachment() throws Exception {
        InvoiceResponse dto = new InvoiceResponse(
                10L,
                "INV-202605-P101-R1",
                5L,
                YearMonth.of(2026, 5),
                1,
                20L,
                501L,
                "Nguyen Van A",
                "P101",
                UnitType.APARTMENT,
                new BigDecimal("60.00"),
                LocalDate.of(2026, 5, 25),
                InvoiceStatus.ISSUED,
                InvoicePaymentStatus.UNPAID,
                new BigDecimal("300000"),
                BigDecimal.ZERO,
                new BigDecimal("300000"),
                null,
                9L,
                Instant.parse("2026-05-01T02:00:00Z"),
                9L,
                Instant.parse("2026-05-01T03:00:00Z"),
                null,
                null,
                null,
                0L,
                List.of(new InvoiceLineResponse(
                        1L, 1, 1L, 10L, "Phí quản lý", CalculationMethod.AREA_RATE, "m2",
                        new BigDecimal("60"), new BigDecimal("5000"),
                        new BigDecimal("300000"), BigDecimal.ZERO, new BigDecimal("300000"))));

        when(service.get(10L)).thenReturn(dto);

        MvcResult res = mvc.perform(get("/api/v1/invoices/10/export/excel")
                        .accept(MediaType.parseMediaType(EXCEL_MIME)))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", containsString(EXCEL_MIME)))
                .andExpect(header().string("Content-Disposition", containsString("INV-202605-P101-R1.xlsx")))
                .andReturn();

        byte[] content = res.getResponse().getContentAsByteArray();
        assertTrue(content.length > 0);
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(content))) {
            assertEquals("PhieuBaoPhi", wb.getSheetAt(0).getSheetName());
        }
    }

    @Test
    void exportSummaryExcelReturnsValidWorkbookAnd404PropagatesCleanly() throws Exception {
        when(service.searchForExport(null, null, YearMonth.of(2026, 5), null, null))
                .thenReturn(List.of(new InvoiceSummaryResponse(
                        10L, "INV-202605-P101-R1", 5L, YearMonth.of(2026, 5), 1,
                        501L, "Nguyen Van A", "P101", UnitType.APARTMENT,
                        LocalDate.of(2026, 5, 25), InvoiceStatus.ISSUED, InvoicePaymentStatus.UNPAID,
                        new BigDecimal("300000"), BigDecimal.ZERO, new BigDecimal("300000"),
                        Instant.parse("2026-05-01T03:00:00Z"), 0L)));

        MvcResult summaryRes = mvc.perform(get("/api/v1/invoices/export/excel")
                        .param("billingMonth", "2026-05"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", containsString(EXCEL_MIME)))
                .andExpect(header().string("Content-Disposition", containsString("invoices-2026-05.xlsx")))
                .andReturn();

        try (XSSFWorkbook wb = new XSSFWorkbook(
                new ByteArrayInputStream(summaryRes.getResponse().getContentAsByteArray()))) {
            assertEquals("DanhSachHoaDon", wb.getSheetAt(0).getSheetName());
        }

        when(service.get(999L)).thenThrow(new ResourceNotFoundException("Invoice", "id", 999L));
        mvc.perform(get("/api/v1/invoices/999/export/excel"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mvc.perform(get("/api/v1/invoices/999/export/excel")
                        .accept(MediaType.parseMediaType(EXCEL_MIME), MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mvc.perform(get("/api/v1/invoices/999/export/excel")
                        .accept(MediaType.parseMediaType(EXCEL_MIME)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }
}

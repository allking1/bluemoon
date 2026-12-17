package com.project.bluemoon.billing.controller;

import com.project.bluemoon.billing.dto.request.CancelInvoiceRequest;
import com.project.bluemoon.billing.dto.request.CreateInvoiceRequest;
import com.project.bluemoon.billing.dto.request.GenerateMonthlyInvoicesRequest;
import com.project.bluemoon.billing.dto.request.ReplaceInvoiceRequest;
import com.project.bluemoon.billing.dto.request.UpdateInvoiceRequest;
import com.project.bluemoon.billing.dto.response.InvoiceResponse;
import com.project.bluemoon.billing.dto.response.InvoiceSummaryResponse;
import com.project.bluemoon.billing.dto.response.MonthlyInvoiceGenerationResponse;
import com.project.bluemoon.billing.entity.InvoiceStatus;
import com.project.bluemoon.billing.service.InvoiceExcelExporter;
import com.project.bluemoon.billing.service.InvoiceService;
import com.project.bluemoon.shared.api.PageResponse;
import jakarta.validation.Valid;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.YearMonth;
import java.util.List;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/invoices")
public class InvoiceController {
    private static final String EXCEL_MIME =
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    private static final MediaType EXCEL_MEDIA_TYPE = MediaType.parseMediaType(EXCEL_MIME);

    private final InvoiceService service;
    private final InvoiceExcelExporter excelExporter;

    public InvoiceController(InvoiceService service, InvoiceExcelExporter excelExporter) {
        this.service = service;
        this.excelExporter = excelExporter;
    }

    @PostMapping
    public ResponseEntity<InvoiceResponse> createDraft(
            @Valid @RequestBody CreateInvoiceRequest request) {
        InvoiceResponse response = service.createDraft(request);
        return ResponseEntity
                .created(URI.create("/api/v1/invoices/" + response.id()))
                .body(response);
    }

    @PostMapping("/generate-monthly")
    public ResponseEntity<MonthlyInvoiceGenerationResponse> generateMonthly(
            @Valid @RequestBody GenerateMonthlyInvoicesRequest request) {
        return ResponseEntity.ok(service.generateMonthlyBatch(request));
    }

    @GetMapping
    public ResponseEntity<PageResponse<InvoiceSummaryResponse>> search(
            @RequestParam(required = false) Long unitId,
            @RequestParam(required = false) Long billedPersonId,
            @RequestParam(required = false) YearMonth billingMonth,
            @RequestParam(required = false) InvoiceStatus status,
            @RequestParam(required = false) String unitCode,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(
                service.search(unitId, billedPersonId, billingMonth, status, unitCode, page, size));
    }

    @GetMapping("/{invoiceId}")
    public ResponseEntity<InvoiceResponse> get(@PathVariable long invoiceId) {
        return ResponseEntity.ok(service.get(invoiceId));
    }

    @GetMapping("/{invoiceId}/export/excel")
    public ResponseEntity<byte[]> exportSingleExcel(@PathVariable long invoiceId) {
        InvoiceResponse invoice = service.get(invoiceId);
        byte[] content = excelExporter.exportInvoice(invoice);
        String baseName = invoice.invoiceNumber() != null && !invoice.invoiceNumber().isBlank()
                ? invoice.invoiceNumber().replaceAll("[^A-Za-z0-9._-]", "_")
                : "invoice-" + invoiceId;
        return buildExcelResponse(content, baseName + ".xlsx");
    }

    @GetMapping("/export/excel")
    public ResponseEntity<byte[]> exportSummaryExcel(
            @RequestParam(required = false) Long unitId,
            @RequestParam(required = false) Long billedPersonId,
            @RequestParam(required = false) YearMonth billingMonth,
            @RequestParam(required = false) InvoiceStatus status,
            @RequestParam(required = false) String unitCode) {
        List<InvoiceSummaryResponse> items = service.searchForExport(
                unitId, billedPersonId, billingMonth, status, unitCode);
        byte[] content = excelExporter.exportInvoiceSummary(billingMonth, items);
        String suffix = billingMonth != null ? billingMonth.toString() : "all";
        return buildExcelResponse(content, "invoices-" + suffix + ".xlsx");
    }

    @PutMapping("/{invoiceId}")
    public ResponseEntity<InvoiceResponse> updateDraft(
            @PathVariable long invoiceId,
            @Valid @RequestBody UpdateInvoiceRequest request) {
        return ResponseEntity.ok(service.updateDraft(invoiceId, request));
    }

    @DeleteMapping("/{invoiceId}")
    public ResponseEntity<Void> deleteDraft(@PathVariable long invoiceId) {
        service.deleteDraft(invoiceId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{invoiceId}/issue")
    public ResponseEntity<InvoiceResponse> issue(@PathVariable long invoiceId) {
        return ResponseEntity.ok(service.issue(invoiceId));
    }

    @PostMapping("/{invoiceId}/cancel")
    public ResponseEntity<InvoiceResponse> cancel(
            @PathVariable long invoiceId,
            @Valid @RequestBody CancelInvoiceRequest request) {
        return ResponseEntity.ok(service.cancel(invoiceId, request));
    }

    @PostMapping("/{invoiceId}/replace")
    public ResponseEntity<InvoiceResponse> replace(
            @PathVariable long invoiceId,
            @Valid @RequestBody ReplaceInvoiceRequest request) {
        InvoiceResponse response = service.replace(invoiceId, request);
        return ResponseEntity
                .created(URI.create("/api/v1/invoices/" + response.id()))
                .body(response);
    }

    private static ResponseEntity<byte[]> buildExcelResponse(byte[] content, String filename) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(EXCEL_MEDIA_TYPE);
        headers.setContentDisposition(
                ContentDisposition.attachment()
                        .filename(filename, StandardCharsets.UTF_8)
                        .build());
        return ResponseEntity.ok().headers(headers).body(content);
    }
}
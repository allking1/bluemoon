package com.project.bluemoon.billing.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.project.bluemoon.billing.dto.response.InvoiceLineResponse;
import com.project.bluemoon.billing.dto.response.InvoiceResponse;
import com.project.bluemoon.billing.dto.response.InvoiceSummaryResponse;
import com.project.bluemoon.billing.entity.CalculationMethod;
import com.project.bluemoon.billing.entity.InvoicePaymentStatus;
import com.project.bluemoon.billing.entity.InvoiceStatus;
import com.project.bluemoon.property.api.UnitType;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

class InvoiceExcelExporterTest {
    private static final Clock FIXED_CLOCK =
            Clock.fixed(Instant.parse("2026-06-10T03:30:00Z"), ZoneOffset.UTC);

    private final InvoiceExcelExporter exporter = new InvoiceExcelExporter(FIXED_CLOCK);

    @Test
    void convertsVietnameseVndAmountsAccurately() {
        assertEquals("Không đồng", VietnameseAmountWords.toVietnamese(BigDecimal.ZERO));
        assertEquals("Mười lăm nghìn đồng", VietnameseAmountWords.toVietnamese(new BigDecimal("15000")));
        assertEquals(
                "Bốn trăm chín mươi mốt nghìn bốn trăm năm mươi ba đồng",
                VietnameseAmountWords.toVietnamese(new BigDecimal("491453")));
        assertEquals(
                "Một triệu hai trăm lẻ năm nghìn đồng",
                VietnameseAmountWords.toVietnamese(new BigDecimal("1205000")));
        assertEquals(
                "Hai mươi lăm triệu đồng",
                VietnameseAmountWords.toVietnamese(new BigDecimal("25000000")));
        assertEquals(
                "Một tỷ đồng",
                VietnameseAmountWords.toVietnamese(new BigDecimal("1000000000")));
        assertEquals(
                "Một nghìn tỷ đồng",
                VietnameseAmountWords.toVietnamese(new BigDecimal("1000000000000")));
        assertEquals(
                "Một nghìn không trăm lẻ năm tỷ đồng",
                VietnameseAmountWords.toVietnamese(new BigDecimal("1005000000000")));
    }

    @Test
    void exportsSingleInvoiceFromTemplateWithDynamicLinesWordsAndThreeSignatures() throws Exception {
        InvoiceResponse invoice = new InvoiceResponse(
                10L,
                "INV-202606-P101-R1",
                5L,
                YearMonth.of(2026, 6),
                1,
                20L,
                501L,
                "Nguyen Van A",
                "P101",
                UnitType.APARTMENT,
                new BigDecimal("75.50"),
                LocalDate.of(2026, 6, 25),
                InvoiceStatus.ISSUED,
                InvoicePaymentStatus.PARTIALLY_PAID,
                new BigDecimal("950000"),
                new BigDecimal("500000"),
                new BigDecimal("450000"),
                null,
                9L,
                Instant.parse("2026-06-01T02:00:00Z"),
                9L,
                Instant.parse("2026-06-01T03:00:00Z"),
                null,
                null,
                null,
                0L,
                List.of(
                        new InvoiceLineResponse(1L, 1, 1L, 10L, "Phí quản lý",
                                CalculationMethod.AREA_RATE, "m2", new BigDecimal("75.50"),
                                new BigDecimal("6000"), new BigDecimal("453000"),
                                new BigDecimal("453000"), BigDecimal.ZERO),
                        new InvoiceLineResponse(2L, 2, 2L, 11L, "Phí gửi xe ô tô",
                                CalculationMethod.FIXED, "xe", BigDecimal.ONE,
                                new BigDecimal("350000"), new BigDecimal("350000"),
                                new BigDecimal("47000"), new BigDecimal("303000")),
                        new InvoiceLineResponse(3L, 3, 3L, null, "Phí nước sinh hoạt",
                                CalculationMethod.QUANTITY_RATE, "m3", new BigDecimal("10"),
                                new BigDecimal("10000"), new BigDecimal("100000"),
                                BigDecimal.ZERO, new BigDecimal("100000")),
                        new InvoiceLineResponse(4L, 4, 4L, null, "Phí sửa chữa phát sinh ngoài kỳ",
                                CalculationMethod.EXTERNAL_AMOUNT, "đợt", BigDecimal.ONE,
                                new BigDecimal("47000"), new BigDecimal("47000"),
                                BigDecimal.ZERO, new BigDecimal("47000"))));

        byte[] bytes = exporter.exportInvoice(invoice);
        assertTrue(bytes.length > 0);

        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            Sheet sheet = wb.getSheetAt(0);
            String allText = collectAllText(sheet);

            assertFalse(allText.contains("{{"), "No raw template placeholders may remain");
            assertTrue(allText.contains("INV-202606-P101-R1"));
            assertTrue(allText.contains("Nguyen Van A"));
            assertTrue(allText.contains("Phí quản lý"));
            assertTrue(allText.contains("Phí sửa chữa phát sinh ngoài kỳ"));
            assertTrue(allText.contains("Chín trăm năm mươi nghìn đồng"));
            assertTrue(allText.contains("Bốn trăm năm mươi nghìn đồng"));
            assertTrue(allText.contains("NGƯỜI NỘP TIỀN"));
            assertTrue(allText.contains("NGƯỜI LẬP BIỂU (KẾ TOÁN)"));
            assertTrue(allText.contains("TRƯỞNG BAN QUẢN LÝ"));
            assertTrue(sheet.getNumMergedRegions() >= 10);

            // 4 dòng dữ liệu ở index 10..13, tổng cộng ở index 14
            assertEquals("Phí quản lý", sheet.getRow(10).getCell(1).getStringCellValue());
            assertEquals("Phí sửa chữa phát sinh ngoài kỳ", sheet.getRow(13).getCell(1).getStringCellValue());
            assertEquals("TỔNG CỘNG", sheet.getRow(14).getCell(0).getStringCellValue());
            assertEquals(950000d, sheet.getRow(14).getCell(5).getNumericCellValue());
            assertEquals(500000d, sheet.getRow(14).getCell(6).getNumericCellValue());
            assertEquals(450000d, sheet.getRow(14).getCell(7).getNumericCellValue());
        }
    }

    @Test
    void exportsSummarySheetWithMultipleInvoicesAndEmptyResult() throws Exception {
        List<InvoiceSummaryResponse> items = List.of(
                new InvoiceSummaryResponse(
                        1L, "INV-202606-A101-R1", 10L, YearMonth.of(2026, 6), 1,
                        501L, "Nguyen Van A", "A101", UnitType.APARTMENT,
                        LocalDate.of(2026, 6, 25), InvoiceStatus.ISSUED, InvoicePaymentStatus.PAID,
                        new BigDecimal("400000"), new BigDecimal("400000"), BigDecimal.ZERO,
                        Instant.parse("2026-06-01T02:00:00Z"), 0L),
                new InvoiceSummaryResponse(
                        2L, "INV-202606-A102-R1", 11L, YearMonth.of(2026, 6), 1,
                        502L, "Tran Thi B", "A102", UnitType.PENTHOUSE,
                        LocalDate.of(2026, 6, 25), InvoiceStatus.ISSUED, InvoicePaymentStatus.UNPAID,
                        new BigDecimal("600000"), BigDecimal.ZERO, new BigDecimal("600000"),
                        Instant.parse("2026-06-01T02:00:00Z"), 0L));

        byte[] bytes = exporter.exportInvoiceSummary(YearMonth.of(2026, 6), items);
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            Sheet sheet = wb.getSheetAt(0);
            String allText = collectAllText(sheet);
            assertFalse(allText.contains("{{"));
            assertTrue(allText.contains("INV-202606-A101-R1"));
            assertTrue(allText.contains("Tran Thi B"));
            assertTrue(allText.contains("TRƯỞNG BAN QUẢN LÝ"));
            assertEquals("TỔNG CỘNG", sheet.getRow(7).getCell(0).getStringCellValue());
            assertEquals(1000000d, sheet.getRow(7).getCell(8).getNumericCellValue());
            assertEquals(400000d, sheet.getRow(7).getCell(9).getNumericCellValue());
            assertEquals(600000d, sheet.getRow(7).getCell(10).getNumericCellValue());
        }

        byte[] emptyBytes = exporter.exportInvoiceSummary(null, List.of());
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(emptyBytes))) {
            Sheet sheet = wb.getSheetAt(0);
            String allText = collectAllText(sheet);
            assertFalse(allText.contains("{{"));
            assertTrue(allText.contains("Tất cả các kỳ"));
            assertTrue(allText.contains("Không có hóa đơn phù hợp bộ lọc"));
        }
    }

    @Test
    void exportsCancelledSingleInvoiceWithReasonAndWrappedWords() throws Exception {
        InvoiceResponse cancelled = new InvoiceResponse(
                11L,
                "INV-202606-P101-R1",
                5L,
                YearMonth.of(2026, 6),
                1,
                20L,
                501L,
                "Nguyen Van A",
                "P101",
                UnitType.APARTMENT,
                new BigDecimal("75.50"),
                LocalDate.of(2026, 6, 25),
                InvoiceStatus.CANCELLED,
                InvoicePaymentStatus.UNPAID,
                new BigDecimal("1005453000"),
                BigDecimal.ZERO,
                new BigDecimal("1005453000"),
                null,
                9L,
                Instant.parse("2026-06-01T02:00:00Z"),
                9L,
                Instant.parse("2026-06-01T03:00:00Z"),
                9L,
                Instant.parse("2026-06-02T03:00:00Z"),
                "Nhập sai diện tích",
                1L,
                List.of(new InvoiceLineResponse(1L, 1, 1L, 10L, "Phí quản lý",
                        CalculationMethod.AREA_RATE, "m2", new BigDecimal("75.50"),
                        new BigDecimal("13317258"), new BigDecimal("1005453000"),
                        BigDecimal.ZERO, new BigDecimal("1005453000"))));

        byte[] bytes = exporter.exportInvoice(cancelled);
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            Sheet sheet = wb.getSheetAt(0);
            String allText = collectAllText(sheet);
            assertTrue(allText.contains("Lưu ý: Hóa đơn đã bị hủy — Lý do: Nhập sai diện tích"));
            assertTrue(sheet.getRow(12).getCell(0).getCellStyle().getWrapText());
        }
    }

    @Test
    void summaryTotalsExcludeCancelledInvoices() throws Exception {
        List<InvoiceSummaryResponse> items = List.of(
                new InvoiceSummaryResponse(
                        1L, "INV-202606-A101-R1", 10L, YearMonth.of(2026, 6), 1,
                        501L, "Nguyen Van A", "A101", UnitType.APARTMENT,
                        LocalDate.of(2026, 6, 25), InvoiceStatus.CANCELLED, InvoicePaymentStatus.UNPAID,
                        new BigDecimal("600000"), BigDecimal.ZERO, new BigDecimal("600000"),
                        Instant.parse("2026-06-01T02:00:00Z"), 1L),
                new InvoiceSummaryResponse(
                        2L, "INV-202606-A101-R2", 10L, YearMonth.of(2026, 6), 2,
                        501L, "Nguyen Van A", "A101", UnitType.APARTMENT,
                        LocalDate.of(2026, 6, 25), InvoiceStatus.ISSUED, InvoicePaymentStatus.PARTIALLY_PAID,
                        new BigDecimal("600000"), new BigDecimal("200000"), new BigDecimal("400000"),
                        Instant.parse("2026-06-02T02:00:00Z"), 0L));

        byte[] bytes = exporter.exportInvoiceSummary(YearMonth.of(2026, 6), items);
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            Sheet sheet = wb.getSheetAt(0);
            String allText = collectAllText(sheet);
            assertTrue(allText.contains("INV-202606-A101-R1"));
            assertTrue(allText.contains("INV-202606-A101-R2"));
            assertEquals("TỔNG CỘNG (không tính HĐ đã hủy)", sheet.getRow(7).getCell(0).getStringCellValue());
            assertEquals(600000d, sheet.getRow(7).getCell(8).getNumericCellValue());
            assertEquals(200000d, sheet.getRow(7).getCell(9).getNumericCellValue());
            assertEquals(400000d, sheet.getRow(7).getCell(10).getNumericCellValue());
        }
    }

    private static String collectAllText(Sheet sheet) {
        List<String> parts = new ArrayList<>();
        for (Row row : sheet) {
            for (Cell cell : row) {
                if (cell.getCellType() == CellType.STRING) {
                    parts.add(cell.getStringCellValue());
                } else if (cell.getCellType() == CellType.NUMERIC) {
                    parts.add(Double.toString(cell.getNumericCellValue()));
                }
            }
        }
        return String.join("\n", parts);
    }
}

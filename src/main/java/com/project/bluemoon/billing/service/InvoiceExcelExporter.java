package com.project.bluemoon.billing.service;

import com.project.bluemoon.billing.dto.response.InvoiceLineResponse;
import com.project.bluemoon.billing.dto.response.InvoiceResponse;
import com.project.bluemoon.billing.dto.response.InvoiceSummaryResponse;
import com.project.bluemoon.billing.entity.InvoicePaymentStatus;
import com.project.bluemoon.billing.entity.InvoiceStatus;
import com.project.bluemoon.property.api.UnitType;
import com.project.bluemoon.shared.time.TimeConstants;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/**
 * Xuất hóa đơn và bảng tổng hợp hóa đơn ra Excel (.xlsx) từ các form mẫu sẵn có
 * trong {@code src/main/resources/templates/billing/}, thay placeholder header rồi append
 * dữ liệu, tổng cộng, số tiền bằng chữ và khung chữ ký cuối đơn.
 */
@Component
public class InvoiceExcelExporter {
    private static final String TEMPLATE_SINGLE = "templates/billing/invoice_template.xlsx";
    private static final String TEMPLATE_SUMMARY = "templates/billing/invoice_summary_template.xlsx";
    private static final String FONT_NAME = "Times New Roman";

    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter MONTH_FORMAT = DateTimeFormatter.ofPattern("MM/yyyy");
    private static final DateTimeFormatter DATE_TIME_FORMAT =
            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private final Clock clock;

    public InvoiceExcelExporter(Clock clock) {
        this.clock = clock;
    }

    public byte[] exportInvoice(InvoiceResponse invoice) {
        try (InputStream in = new ClassPathResource(TEMPLATE_SINGLE).getInputStream();
                XSSFWorkbook wb = new XSSFWorkbook(in)) {
            Sheet sheet = wb.getSheetAt(0);

            Map<String, String> placeholders = Map.ofEntries(
                    Map.entry("{{billingMonth}}", formatMonth(invoice.billingMonth())),
                    Map.entry("{{invoiceNumber}}", safeText(invoice.invoiceNumber())),
                    Map.entry("{{unitCode}}", safeText(invoice.unitCodeSnapshot())),
                    Map.entry("{{unitType}}", formatUnitType(invoice.unitTypeSnapshot())),
                    Map.entry("{{billableAreaM2}}", formatArea(invoice.billableAreaM2Snapshot())),
                    Map.entry("{{dueDate}}", formatDate(invoice.dueDate())),
                    Map.entry("{{billedPersonName}}", safeText(invoice.billedPersonNameSnapshot())),
                    Map.entry("{{status}}", formatStatus(invoice.status())),
                    Map.entry("{{issuedAt}}", formatInstant(invoice.issuedAt(), "Chưa phát hành")),
                    Map.entry("{{paymentStatus}}", formatPaymentStatus(invoice.paymentStatus())));
            replacePlaceholders(sheet, 0, 9, placeholders);

            final int dataStartRow = 10;
            final int totalProtoRowIdx = 11;
            PrototypeRow dataProto = capturePrototypeAndRemoveRow(sheet, dataStartRow, 8);
            PrototypeRow totalProto = capturePrototypeAndRemoveRow(sheet, totalProtoRowIdx, 8);

            int rowIdx = dataStartRow;
            List<InvoiceLineResponse> lines = invoice.lines() != null ? invoice.lines() : List.of();
            if (lines.isEmpty()) {
                writeEmptyTableNotice(wb, sheet, rowIdx++, 0, 7, "Chưa có dòng phí nào");
            } else {
                for (int i = 0; i < lines.size(); i++) {
                    InvoiceLineResponse line = lines.get(i);
                    Row row = sheet.createRow(rowIdx++);
                    float height = line.descriptionSnapshot() != null
                                    && line.descriptionSnapshot().length() > 36
                            ? 30f
                            : dataProto.heightPt();
                    row.setHeightInPoints(height);
                    setNumericCell(row, 0, i + 1, dataProto.styles()[0]);
                    setTextCell(row, 1, line.descriptionSnapshot(), dataProto.styles()[1]);
                    setTextCell(row, 2, line.unitOfMeasureSnapshot(), dataProto.styles()[2]);
                    setDecimalCell(row, 3, line.quantity(), dataProto.styles()[3]);
                    setDecimalCell(row, 4, line.unitPrice(), dataProto.styles()[4]);
                    setDecimalCell(row, 5, line.amount(), dataProto.styles()[5]);
                    setDecimalCell(row, 6, line.paidAmount(), dataProto.styles()[6]);
                    setDecimalCell(row, 7, line.remainingAmount(), dataProto.styles()[7]);
                }
            }

            // Dòng tổng cộng
            Row totalRow = sheet.createRow(rowIdx);
            totalRow.setHeightInPoints(totalProto.heightPt());
            for (int c = 0; c <= 4; c++) {
                Cell cell = totalRow.createCell(c);
                if (c == 0) {
                    cell.setCellValue("TỔNG CỘNG");
                }
                cell.setCellStyle(totalProto.styles()[c]);
            }
            sheet.addMergedRegion(new CellRangeAddress(rowIdx, rowIdx, 0, 4));
            setDecimalCell(totalRow, 5, invoice.totalAmount(), totalProto.styles()[5]);
            setDecimalCell(totalRow, 6, invoice.totalPaidAmount(), totalProto.styles()[6]);
            setDecimalCell(totalRow, 7, invoice.remainingAmount(), totalProto.styles()[7]);
            rowIdx++;

            // Số tiền bằng chữ
            CellStyle wordsStyle = createBodyTextStyle(wb, 11, false, true, HorizontalAlignment.LEFT);
            wordsStyle.setWrapText(true);
            String totalWordsText = "Bằng chữ (tổng phải thu): "
                    + VietnameseAmountWords.toVietnamese(invoice.totalAmount());
            rowIdx = appendMergedLine(
                    sheet, rowIdx, 0, 7,
                    totalWordsText,
                    wordsStyle, totalWordsText.length() > 75 ? 32f : 22f);
            if (invoice.totalPaidAmount() != null
                    && invoice.totalPaidAmount().compareTo(BigDecimal.ZERO) > 0
                    && invoice.remainingAmount() != null
                    && invoice.remainingAmount().compareTo(BigDecimal.ZERO) > 0) {
                String remainingWordsText = "Còn lại bằng chữ: "
                        + VietnameseAmountWords.toVietnamese(invoice.remainingAmount());
                rowIdx = appendMergedLine(
                        sheet, rowIdx, 0, 7,
                        remainingWordsText,
                        wordsStyle, remainingWordsText.length() > 75 ? 32f : 22f);
            }
            if (invoice.status() == InvoiceStatus.CANCELLED
                    && invoice.cancellationReason() != null
                    && !invoice.cancellationReason().isBlank()) {
                String cancelNotice = "Lưu ý: Hóa đơn đã bị hủy — Lý do: "
                        + invoice.cancellationReason().trim();
                rowIdx = appendMergedLine(
                        sheet, rowIdx, 0, 7,
                        cancelNotice,
                        wordsStyle, cancelNotice.length() > 75 ? 32f : 22f);
            }

            // Khoảng trống + ngày tháng + khung chữ ký 3 cột
            Row spacer = sheet.createRow(rowIdx++);
            spacer.setHeightInPoints(10f);

            ZonedDateTime nowVn = clock.instant().atZone(TimeConstants.BUSINESS_ZONE);
            String dateCaption = String.format(
                    "Ngày %02d tháng %02d năm %d",
                    nowVn.getDayOfMonth(), nowVn.getMonthValue(), nowVn.getYear());
            CellStyle dateStyle = createBodyTextStyle(wb, 11, false, true, HorizontalAlignment.CENTER);
            rowIdx = appendMergedLine(sheet, rowIdx, 5, 7, dateCaption, dateStyle, 20f);

            CellStyle sigTitleStyle = createBodyTextStyle(wb, 11, true, false, HorizontalAlignment.CENTER);
            CellStyle sigSubStyle = createBodyTextStyle(wb, 10, false, true, HorizontalAlignment.CENTER);

            Row sigTitleRow = sheet.createRow(rowIdx);
            sigTitleRow.setHeightInPoints(20f);
            setMergedRangeText(sheet, sigTitleRow, 0, 1, "NGƯỜI NỘP TIỀN", sigTitleStyle);
            setMergedRangeText(sheet, sigTitleRow, 2, 4, "NGƯỜI LẬP BIỂU (KẾ TOÁN)", sigTitleStyle);
            setMergedRangeText(sheet, sigTitleRow, 5, 7, "TRƯỞNG BAN QUẢN LÝ", sigTitleStyle);
            rowIdx++;

            Row sigSubRow = sheet.createRow(rowIdx);
            sigSubRow.setHeightInPoints(18f);
            setMergedRangeText(sheet, sigSubRow, 0, 1, "(Ký, ghi rõ họ tên)", sigSubStyle);
            setMergedRangeText(sheet, sigSubRow, 2, 4, "(Ký, ghi rõ họ tên)", sigSubStyle);
            setMergedRangeText(sheet, sigSubRow, 5, 7, "(Ký, đóng dấu)", sigSubStyle);
            rowIdx++;

            // Chừa khoảng trống ký tên & set print area
            for (int k = 0; k < 3; k++) {
                Row signBlank = sheet.createRow(rowIdx++);
                signBlank.setHeightInPoints(18f);
            }
            wb.setPrintArea(0, 0, 7, 0, rowIdx - 1);

            return writeToBytes(wb);
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to export invoice Excel workbook", ex);
        }
    }

    public byte[] exportInvoiceSummary(YearMonth billingMonth, List<InvoiceSummaryResponse> items) {
        try (InputStream in = new ClassPathResource(TEMPLATE_SUMMARY).getInputStream();
                XSSFWorkbook wb = new XSSFWorkbook(in)) {
            Sheet sheet = wb.getSheetAt(0);

            ZonedDateTime nowVn = clock.instant().atZone(TimeConstants.BUSINESS_ZONE);
            Map<String, String> placeholders = Map.of(
                    "{{billingMonth}}", billingMonth != null ? billingMonth.format(MONTH_FORMAT) : "Tất cả các kỳ",
                    "{{exportedAt}}", nowVn.format(DATE_TIME_FORMAT));
            replacePlaceholders(sheet, 0, 4, placeholders);

            final int dataStartRow = 5;
            final int totalProtoRowIdx = 6;
            PrototypeRow dataProto = capturePrototypeAndRemoveRow(sheet, dataStartRow, 11);
            PrototypeRow totalProto = capturePrototypeAndRemoveRow(sheet, totalProtoRowIdx, 11);

            BigDecimal sumTotal = BigDecimal.ZERO;
            BigDecimal sumPaid = BigDecimal.ZERO;
            BigDecimal sumRemaining = BigDecimal.ZERO;
            boolean hasCancelled = false;

            int rowIdx = dataStartRow;
            List<InvoiceSummaryResponse> safeItems = items != null ? items : List.of();
            if (safeItems.isEmpty()) {
                writeEmptyTableNotice(wb, sheet, rowIdx++, 0, 10, "Không có hóa đơn phù hợp bộ lọc");
            } else {
                for (int i = 0; i < safeItems.size(); i++) {
                    InvoiceSummaryResponse inv = safeItems.get(i);
                    Row row = sheet.createRow(rowIdx++);
                    row.setHeightInPoints(dataProto.heightPt());
                    setNumericCell(row, 0, i + 1, dataProto.styles()[0]);
                    setTextCell(row, 1, inv.invoiceNumber(), dataProto.styles()[1]);
                    setTextCell(row, 2, inv.unitCodeSnapshot(), dataProto.styles()[2]);
                    setTextCell(row, 3, formatMonth(inv.billingMonth()), dataProto.styles()[3]);
                    setTextCell(row, 4, inv.billedPersonNameSnapshot(), dataProto.styles()[4]);
                    setTextCell(row, 5, formatDate(inv.dueDate()), dataProto.styles()[5]);
                    setTextCell(row, 6, formatStatus(inv.status()), dataProto.styles()[6]);
                    setTextCell(row, 7, formatPaymentStatus(inv.paymentStatus()), dataProto.styles()[7]);
                    setDecimalCell(row, 8, inv.totalAmount(), dataProto.styles()[8]);
                    setDecimalCell(row, 9, inv.totalPaidAmount(), dataProto.styles()[9]);
                    setDecimalCell(row, 10, inv.remainingAmount(), dataProto.styles()[10]);

                    if (inv.status() == InvoiceStatus.CANCELLED) {
                        hasCancelled = true;
                    } else {
                        if (inv.totalAmount() != null) {
                            sumTotal = sumTotal.add(inv.totalAmount());
                        }
                        if (inv.totalPaidAmount() != null) {
                            sumPaid = sumPaid.add(inv.totalPaidAmount());
                        }
                        if (inv.remainingAmount() != null) {
                            sumRemaining = sumRemaining.add(inv.remainingAmount());
                        }
                    }
                }
            }

            Row totalRow = sheet.createRow(rowIdx);
            totalRow.setHeightInPoints(totalProto.heightPt());
            String totalLabel = hasCancelled
                    ? "TỔNG CỘNG (không tính HĐ đã hủy)"
                    : "TỔNG CỘNG";
            for (int c = 0; c <= 7; c++) {
                Cell cell = totalRow.createCell(c);
                if (c == 0) {
                    cell.setCellValue(totalLabel);
                }
                cell.setCellStyle(totalProto.styles()[c]);
            }
            sheet.addMergedRegion(new CellRangeAddress(rowIdx, rowIdx, 0, 7));
            setDecimalCell(totalRow, 8, sumTotal, totalProto.styles()[8]);
            setDecimalCell(totalRow, 9, sumPaid, totalProto.styles()[9]);
            setDecimalCell(totalRow, 10, sumRemaining, totalProto.styles()[10]);
            rowIdx++;

            Row spacer = sheet.createRow(rowIdx++);
            spacer.setHeightInPoints(10f);

            String dateCaption = String.format(
                    "Ngày %02d tháng %02d năm %d",
                    nowVn.getDayOfMonth(), nowVn.getMonthValue(), nowVn.getYear());
            CellStyle dateStyle = createBodyTextStyle(wb, 11, false, true, HorizontalAlignment.CENTER);
            rowIdx = appendMergedLine(sheet, rowIdx, 5, 10, dateCaption, dateStyle, 20f);

            CellStyle sigTitleStyle = createBodyTextStyle(wb, 11, true, false, HorizontalAlignment.CENTER);
            CellStyle sigSubStyle = createBodyTextStyle(wb, 10, false, true, HorizontalAlignment.CENTER);

            Row sigTitleRow = sheet.createRow(rowIdx);
            sigTitleRow.setHeightInPoints(20f);
            setMergedRangeText(sheet, sigTitleRow, 0, 4, "NGƯỜI LẬP BIỂU (KẾ TOÁN)", sigTitleStyle);
            setMergedRangeText(sheet, sigTitleRow, 5, 10, "TRƯỞNG BAN QUẢN LÝ", sigTitleStyle);
            rowIdx++;

            Row sigSubRow = sheet.createRow(rowIdx);
            sigSubRow.setHeightInPoints(18f);
            setMergedRangeText(sheet, sigSubRow, 0, 4, "(Ký, ghi rõ họ tên)", sigSubStyle);
            setMergedRangeText(sheet, sigSubRow, 5, 10, "(Ký, đóng dấu)", sigSubStyle);
            rowIdx++;

            for (int k = 0; k < 3; k++) {
                Row signBlank = sheet.createRow(rowIdx++);
                signBlank.setHeightInPoints(18f);
            }
            wb.setPrintArea(0, 0, 10, 0, rowIdx - 1);

            return writeToBytes(wb);
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to export invoice summary Excel workbook", ex);
        }
    }

    private static void replacePlaceholders(
            Sheet sheet, int firstRow, int lastRow, Map<String, String> values) {
        for (int r = firstRow; r <= lastRow; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            for (Cell cell : row) {
                if (cell.getCellType() == CellType.STRING) {
                    String text = cell.getStringCellValue();
                    if (text != null && text.contains("{{")) {
                        String updated = text;
                        for (Map.Entry<String, String> entry : values.entrySet()) {
                            updated = updated.replace(entry.getKey(), entry.getValue());
                        }
                        cell.setCellValue(updated);
                    }
                }
            }
        }
    }

    private static PrototypeRow capturePrototypeAndRemoveRow(Sheet sheet, int rowIdx, int colCount) {
        Row row = sheet.getRow(rowIdx);
        if (row == null) {
            throw new IllegalStateException("Missing prototype row " + rowIdx + " in Excel template");
        }
        float heightPt = row.getHeightInPoints() > 0 ? row.getHeightInPoints() : 21f;
        CellStyle[] styles = new CellStyle[colCount];
        for (int c = 0; c < colCount; c++) {
            Cell cell = row.getCell(c);
            styles[c] = cell != null ? cell.getCellStyle() : null;
        }
        removeMergedRegionsOnRow(sheet, rowIdx);
        sheet.removeRow(row);
        return new PrototypeRow(heightPt, styles);
    }

    private static void removeMergedRegionsOnRow(Sheet sheet, int rowIdx) {
        for (int i = sheet.getNumMergedRegions() - 1; i >= 0; i--) {
            CellRangeAddress region = sheet.getMergedRegion(i);
            if (region.getFirstRow() == rowIdx) {
                sheet.removeMergedRegion(i);
            }
        }
    }

    private static void writeEmptyTableNotice(
            Workbook wb, Sheet sheet, int rowIdx, int firstCol, int lastCol, String message) {
        CellStyle style = createBodyTextStyle(wb, 11, false, true, HorizontalAlignment.CENTER);
        style.setBorderTop(BorderStyle.THIN);
        style.setBorderBottom(BorderStyle.THIN);
        style.setBorderLeft(BorderStyle.THIN);
        style.setBorderRight(BorderStyle.THIN);
        appendMergedLine(sheet, rowIdx, firstCol, lastCol, message, style, 22f);
    }

    private static int appendMergedLine(
            Sheet sheet, int rowIdx, int firstCol, int lastCol,
            String text, CellStyle style, float heightPt) {
        Row row = sheet.createRow(rowIdx);
        row.setHeightInPoints(heightPt);
        setMergedRangeText(sheet, row, firstCol, lastCol, text, style);
        return rowIdx + 1;
    }

    private static void setMergedRangeText(
            Sheet sheet, Row row, int firstCol, int lastCol, String text, CellStyle style) {
        for (int c = firstCol; c <= lastCol; c++) {
            Cell cell = row.createCell(c);
            if (c == firstCol) {
                cell.setCellValue(safeText(text));
            }
            if (style != null) {
                cell.setCellStyle(style);
            }
        }
        if (lastCol > firstCol) {
            sheet.addMergedRegion(new CellRangeAddress(row.getRowNum(), row.getRowNum(), firstCol, lastCol));
        }
    }

    private static void setNumericCell(Row row, int col, int value, CellStyle style) {
        Cell cell = row.createCell(col);
        cell.setCellValue(value);
        if (style != null) {
            cell.setCellStyle(style);
        }
    }

    private static void setDecimalCell(Row row, int col, BigDecimal value, CellStyle style) {
        Cell cell = row.createCell(col);
        cell.setCellValue(value != null ? value.doubleValue() : 0d);
        if (style != null) {
            cell.setCellStyle(style);
        }
    }

    private static void setTextCell(Row row, int col, String value, CellStyle style) {
        Cell cell = row.createCell(col);
        cell.setCellValue(safeText(value));
        if (style != null) {
            cell.setCellStyle(style);
        }
    }

    private static CellStyle createBodyTextStyle(
            Workbook wb, int fontSize, boolean bold, boolean italic, HorizontalAlignment align) {
        CellStyle style = wb.createCellStyle();
        Font font = wb.createFont();
        font.setFontName(FONT_NAME);
        font.setFontHeightInPoints((short) fontSize);
        font.setBold(bold);
        font.setItalic(italic);
        style.setFont(font);
        style.setAlignment(align);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        return style;
    }

    private static byte[] writeToBytes(Workbook wb) throws IOException {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream(8192)) {
            wb.write(out);
            return out.toByteArray();
        }
    }

    private static String safeText(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        char first = text.charAt(0);
        if (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r') {
            return "'" + text;
        }
        return text;
    }

    private static String formatMonth(YearMonth month) {
        return month != null ? month.format(MONTH_FORMAT) : "";
    }

    private static String formatDate(LocalDate date) {
        return date != null ? date.format(DATE_FORMAT) : "";
    }

    private static String formatInstant(Instant instant, String fallback) {
        if (instant == null) {
            return fallback;
        }
        return instant.atZone(TimeConstants.BUSINESS_ZONE).format(DATE_TIME_FORMAT);
    }

    private static String formatArea(BigDecimal area) {
        if (area == null) {
            return "0";
        }
        return area.stripTrailingZeros().toPlainString();
    }

    private static String formatUnitType(UnitType unitType) {
        if (unitType == null) {
            return "";
        }
        return switch (unitType) {
            case APARTMENT -> "Căn hộ";
            case PENTHOUSE -> "Penthouse";
            case KIOSK -> "Kiot";
        };
    }

    private static String formatStatus(InvoiceStatus status) {
        if (status == null) {
            return "";
        }
        return switch (status) {
            case DRAFT -> "Nháp";
            case ISSUED -> "Đã phát hành";
            case CANCELLED -> "Đã hủy";
        };
    }

    private static String formatPaymentStatus(InvoicePaymentStatus paymentStatus) {
        if (paymentStatus == null) {
            return "";
        }
        return switch (paymentStatus) {
            case UNPAID -> "Chưa thanh toán";
            case PARTIALLY_PAID -> "Thanh toán một phần";
            case PAID -> "Đã thanh toán";
        };
    }

    private record PrototypeRow(float heightPt, CellStyle[] styles) {}
}

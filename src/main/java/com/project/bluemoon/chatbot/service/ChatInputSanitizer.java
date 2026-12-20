package com.project.bluemoon.chatbot.service;

import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Che thông tin định danh cá nhân (CCCD/CMND, số điện thoại, email) trước khi gửi nội dung tới dịch vụ AI bên ngoài,
 * tuân thủ quy tắc bảo vệ dữ liệu cư dân và hạn chế rủi ro trên gói Gemini Free Tier.
 */
@Component
public class ChatInputSanitizer {

    // Email tiêu chuẩn
    private static final Pattern EMAIL_PATTERN = Pattern.compile(
            "[A-Za-z0-9._%+\\-]+@[A-Za-z0-9.\\-]+\\.[A-Za-z]{2,}");

    // CCCD 12 chữ số của Việt Nam (bắt đầu bằng chữ số 0, hỗ trợ phân tách khoảng trắng/gạch nối/dấu chấm)
    private static final Pattern CCCD_12_PATTERN = Pattern.compile(
            "(?<!\\d)0(?:[\\s.\\-]?\\d){11}(?!\\d)");

    // Số điện thoại Việt Nam (0xxxxxxxxx, +84xxxxxxxxx, hoặc 84xxxxxxxxx, hỗ trợ phân tách khoảng trắng/gạch nối/dấu chấm)
    private static final Pattern VN_PHONE_PATTERN = Pattern.compile(
            "(?<!\\d)(?:\\(\\+?84\\)|\\+?84|0)(?:[\\s.\\-]?\\d){9,10}(?!\\d)");

    // CMND 9 chữ số cũ khi đi kèm từ khóa nhận diện (cờ (?iu) bật khớp chữ hoa/thường tiếng Việt Unicode)
    private static final Pattern LABELED_CMND_9_PATTERN = Pattern.compile(
            "(?iu)(cmnd|cccd|căn\\s*cước|chứng\\s*minh\\s*nhân\\s*dân|số\\s*định\\s*danh|hộ\\s*chiếu|passport)([^\\d]{0,16})(\\d{9})(?!\\d)");

    public String sanitize(String text) {
        if (text == null || text.isBlank()) {
            return "";
        }
        String masked = EMAIL_PATTERN.matcher(text).replaceAll("[EMAIL_ĐÃ_ẨN]");
        masked = CCCD_12_PATTERN.matcher(masked).replaceAll("[CCCD_ĐÃ_ẨN]");
        masked = VN_PHONE_PATTERN.matcher(masked).replaceAll("[SĐT_ĐÃ_ẨN]");
        masked = LABELED_CMND_9_PATTERN.matcher(masked).replaceAll("$1$2[CMND_ĐÃ_ẨN]");
        return masked;
    }
}

package com.project.bluemoon.identity.dto.request;

import jakarta.validation.constraints.Size;

public record DisableAccountRequest(
        @Size(max = 220, message = "Lý do vô hiệu hóa tối đa 220 ký tự")
        String reason
) {
}

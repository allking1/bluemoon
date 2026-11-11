package com.project.bluemoon.identity.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public class VerificationSubmitRequest {

    @NotBlank(message = "Họ tên tự khai không được để trống")
    @Size(max = 200, message = "Họ tên tối đa 200 ký tự")
    private String claimedFullName;

    @Size(max = 40, message = "Mã căn hộ tối đa 40 ký tự")
    private String claimedUnitCode;

    public VerificationSubmitRequest() {}

    public VerificationSubmitRequest(String claimedFullName, String claimedUnitCode) {
        this.claimedFullName = claimedFullName;
        this.claimedUnitCode = claimedUnitCode;
    }

    public String getClaimedFullName() {
        return claimedFullName;
    }

    public void setClaimedFullName(String claimedFullName) {
        this.claimedFullName = claimedFullName;
    }

    public String getClaimedUnitCode() {
        return claimedUnitCode;
    }

    public void setClaimedUnitCode(String claimedUnitCode) {
        this.claimedUnitCode = claimedUnitCode;
    }
}

package com.project.bluemoon.identity.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public class RegisterRequest {

    @NotBlank(message = "Tên đăng nhập không được để trống")
    @Size(min = 3, max = 64, message = "Tên đăng nhập phải từ 3 đến 64 ký tự")
    private String username;

    @NotBlank(message = "Mật khẩu không được để trống")
    @Size(min = 6, max = 100, message = "Mật khẩu phải từ 6 đến 100 ký tự")
    private String password;

    @NotBlank(message = "Họ và tên người đăng ký không được để trống")
    @Size(max = 200, message = "Họ và tên tối đa 200 ký tự")
    private String claimedFullName;

    @Size(max = 40, message = "Mã căn hộ chỉ chứa tối đa 40 ký tự")
    private String claimedUnitCode;

    public RegisterRequest() {}

    public RegisterRequest(String username, String password, String claimedFullName, String claimedUnitCode) {
        this.username = username;
        this.password = password;
        this.claimedFullName = claimedFullName;
        this.claimedUnitCode = claimedUnitCode;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getPassword() {
        return password;
    }

    public void setPassword(String password) {
        this.password = password;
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

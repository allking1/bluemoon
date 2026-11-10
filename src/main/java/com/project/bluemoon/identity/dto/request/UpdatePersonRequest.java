package com.project.bluemoon.identity.dto.request;

import com.project.bluemoon.identity.entity.Gender;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public class UpdatePersonRequest {

    @NotBlank(message = "Họ và tên không được để trống")
    @Size(max = 200, message = "Họ và tên tối đa 200 ký tự")
    private String fullName;

    private LocalDate dateOfBirth;

    private Gender gender;

    @Size(max = 32, message = "Số định danh chỉ chứa tối đa 32 ký tự")
    private String identityNumber;

    @Size(max = 15, message = "Số điện thoại chỉ chứa tối đa 15 ký tự")
    private String phoneNumber;

    @Email(message = "Email không đúng định dạng")
    @Size(max = 254, message = "Email chỉ chứa tối đa 254 ký tự")
    private String email;

    @NotNull(message = "Version không được để trống để đảm bảo kiểm soát đồng thời")
    private Long version;

    public UpdatePersonRequest() {}

    public UpdatePersonRequest(String fullName, LocalDate dateOfBirth, Gender gender,
                               String identityNumber, String phoneNumber, String email, Long version) {
        this.fullName = fullName;
        this.dateOfBirth = dateOfBirth;
        this.gender = gender;
        this.identityNumber = identityNumber;
        this.phoneNumber = phoneNumber;
        this.email = email;
        this.version = version;
    }

    public String getFullName() {
        return fullName;
    }

    public void setFullName(String fullName) {
        this.fullName = fullName;
    }

    public LocalDate getDateOfBirth() {
        return dateOfBirth;
    }

    public void setDateOfBirth(LocalDate dateOfBirth) {
        this.dateOfBirth = dateOfBirth;
    }

    public Gender getGender() {
        return gender;
    }

    public void setGender(Gender gender) {
        this.gender = gender;
    }

    public String getIdentityNumber() {
        return identityNumber;
    }

    public void setIdentityNumber(String identityNumber) {
        this.identityNumber = identityNumber;
    }

    public String getPhoneNumber() {
        return phoneNumber;
    }

    public void setPhoneNumber(String phoneNumber) {
        this.phoneNumber = phoneNumber;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public Long getVersion() {
        return version;
    }

    public void setVersion(Long version) {
        this.version = version;
    }
}

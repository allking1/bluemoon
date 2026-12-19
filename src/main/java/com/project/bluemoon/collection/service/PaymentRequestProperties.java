package com.project.bluemoon.collection.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Cấu hình tài khoản nhận tiền VietQR và thời hạn mặc định của yêu cầu thanh toán cư dân.
 */
@Component
@ConfigurationProperties(prefix = "bluemoon.payment")
public class PaymentRequestProperties {
    private String bankBin = "970422";
    private String bankName = "MB Bank (Demo - Không chuyển tiền thật)";
    private String accountNo = "0123456789";
    private String accountName = "BQL CHUNG CU BLUEMOON";
    private int expirationHours = 72;

    public String getBankBin() {
        return bankBin;
    }

    public void setBankBin(String bankBin) {
        this.bankBin = bankBin;
    }

    public String getBankName() {
        return bankName;
    }

    public void setBankName(String bankName) {
        this.bankName = bankName;
    }

    public String getAccountNo() {
        return accountNo;
    }

    public void setAccountNo(String accountNo) {
        this.accountNo = accountNo;
    }

    public String getAccountName() {
        return accountName;
    }

    public void setAccountName(String accountName) {
        this.accountName = accountName;
    }

    public int getExpirationHours() {
        return expirationHours;
    }

    public void setExpirationHours(int expirationHours) {
        this.expirationHours = expirationHours;
    }
}

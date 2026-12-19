package com.project.bluemoon.collection.dto.response;

public record BankTransferInfoResponse(
        String bankBin,
        String bankName,
        String accountNo,
        String accountName) {}

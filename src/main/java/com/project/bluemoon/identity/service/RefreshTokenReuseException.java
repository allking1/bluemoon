package com.project.bluemoon.identity.service;

import org.springframework.security.authentication.BadCredentialsException;

/**
 * Ngoại lệ chuyên biệt khi phát hiện tái sử dụng refresh token đã dùng để controller xóa cookie trình duyệt.
 */
public class RefreshTokenReuseException extends BadCredentialsException {

    public RefreshTokenReuseException(String msg) {
        super(msg);
    }
}

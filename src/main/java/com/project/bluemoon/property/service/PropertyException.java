
package com.project.bluemoon.property.service;

public class PropertyException extends RuntimeException {
    private final String code;

    public PropertyException(String code, String message) {
        super(message);
        this.code = code;
    }

    public PropertyException(String code, String message, Throwable cause) {
        super(message, cause);
        this.code = code;
    }
    
    public String code() { return code; }
}
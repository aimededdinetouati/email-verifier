package com.example.emailverifier.dns;

public class DnsException extends Exception {
    public enum ErrorType {
        TIMEOUT,
        NO_MAIL_CAPABILITY,
        OTHER
    }

    private final ErrorType errorType;

    public DnsException(ErrorType errorType, String message) {
        super(message);
        this.errorType = errorType;
    }

    public DnsException(ErrorType errorType, String message, Throwable cause) {
        super(message, cause);
        this.errorType = errorType;
    }

    public ErrorType getErrorType() {
        return errorType;
    }
}

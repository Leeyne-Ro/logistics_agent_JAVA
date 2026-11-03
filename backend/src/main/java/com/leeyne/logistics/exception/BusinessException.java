package com.leeyne.logistics.exception;

public class BusinessException extends RuntimeException {

    private final ErrorCode errorCodecode;

    public BusinessException(ErrorCode code) {
        super(code.name());
        this.errorCodecode = code;
    }

    public BusinessException(ErrorCode code, Throwable cause) {
        super(code.name(), cause);
        this.errorCodecode = code;
    }

    public ErrorCode getCode() {
        return errorCodecode;
    }
}

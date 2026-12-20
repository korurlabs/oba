package com.korur.oba.dojo.exception.external;

import com.korur.oba.dojo.exception.enums.ExceptionError;

public class InternalProcessException extends RuntimeException {
    private final String code;

    public InternalProcessException(ExceptionError exceptionError, Throwable cause) {
        super(exceptionError.getMessage(), cause);
        this.code = exceptionError.getCode();
    }

    public String getCode() {
        return code;
    }
}

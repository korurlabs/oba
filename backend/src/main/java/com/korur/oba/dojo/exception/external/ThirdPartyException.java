package com.korur.oba.dojo.exception.external;

// 3. Java SDK
import java.util.Map;

import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.exception.enums.ExceptionError;

public class ThirdPartyException extends RuntimeException {
    private final String code;
    private Map<String, Object> errorValues;

    public ThirdPartyException(ExceptionError exceptionError, Exception ex) {
        super(exceptionError.getMessage(), ex);
        this.code = exceptionError.getCode();

        if (ex instanceof ApplicationException applicationException) {
            this.errorValues = applicationException.getErrorValues();
        }
    }

    public String getCode() {
        return code;
    }

    public Map<String, Object> getErrorValues() {
        return errorValues;
    }
}

package com.korur.oba.connect.eurooffice.exception;

// 4. Internal
import com.korur.oba.dojo.exception.enums.ExceptionCategory;
import com.korur.oba.dojo.exception.enums.ExceptionDomainError;

/**
 * Domain-specific error codes for the Euro Office connect domain (EUO).
 *
 * The editor server reaches Oba only through its save callback, so these codes end up in Oba's log and in
 * the callback's error answer, which makes the editor server keep the changes and report the failure.
 */
public enum ExceptionDomainEuroOfficeError implements ExceptionDomainError {

    // The callback named an address outside the editor's file cache; it is never fetched.
    API_EURO_OFFICE_FILE_ADDRESS_REFUSED("EUO_API_001",
            "The edited file address is not a Euro Office file.", ExceptionCategory.API),

    UPS_EURO_OFFICE_FILE_UNAVAILABLE("EUO_UPS_001",
            "The edited file could not be fetched from Euro Office. Try again later.", ExceptionCategory.UPS),
    UPS_EURO_OFFICE_FILE_TOO_LARGE("EUO_UPS_002",
            "The edited file is larger than a document may be.", ExceptionCategory.UPS),

    INT_EURO_OFFICE_NOT_CONFIGURED("EUO_INT_001",
            "The Euro Office integration is not configured.", ExceptionCategory.INT),
    INT_EURO_OFFICE_TOKEN_NOT_SIGNED("EUO_INT_002",
            "The Euro Office token could not be signed.", ExceptionCategory.INT),
    INT_EURO_OFFICE_FILE_NOT_STORED("EUO_INT_003",
            "The edited file could not be stored for saving.", ExceptionCategory.INT);

    private final String code;
    private final String message;
    private final ExceptionCategory category;

    ExceptionDomainEuroOfficeError(String code, String message, ExceptionCategory category) {
        this.code = code;
        this.message = message;
        this.category = category;
    }

    @Override
    public String getCode() {
        return code;
    }

    @Override
    public String getMessage() {
        return message;
    }

    @Override
    public ExceptionCategory getCategory() {
        return category;
    }
}

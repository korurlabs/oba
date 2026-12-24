package com.korur.oba.connect.keycloak.exception;

// 4. Internal
import com.korur.oba.dojo.exception.enums.ExceptionCategory;
import com.korur.oba.dojo.exception.enums.ExceptionDomainError;

/**
 * Purpose:
 * Domain-specific error codes for the Keycloak connect domain (KCK), all upstream: this server may not ask
 * the login server for the registration tokens of Macs.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
public enum ExceptionDomainKeycloakError implements ExceptionDomainError {

    UPS_KEYCLOAK_REGISTRAR_NOT_CONFIGURED("KCK_UPS_001",
            "The Korur login is not configured on this server.", ExceptionCategory.UPS),
    UPS_KEYCLOAK_REALM_NOT_SERVED("KCK_UPS_002",
            "This server may not register the organization's Macs at the login server.", ExceptionCategory.UPS);

    private final String code;
    private final String message;
    private final ExceptionCategory category;

    ExceptionDomainKeycloakError(String code, String message, ExceptionCategory category) {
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

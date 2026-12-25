package com.korur.oba.connect.keycloak.exception;

// 4. Internal
import com.korur.oba.dojo.exception.enums.ExceptionCategory;
import com.korur.oba.dojo.exception.enums.ExceptionDomainError;

/**
 * Purpose:
 * Domain-specific error codes for the Keycloak connect domain (KCK), all upstream: the login server that
 * registers Macs failed, answered something unusable, or this server may not ask it.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-25
 */
public enum ExceptionDomainKeycloakError implements ExceptionDomainError {

    UPS_KEYCLOAK_REGISTRAR_NOT_CONFIGURED("KCK_UPS_001",
            "The Korur login is not configured on this server.", ExceptionCategory.UPS),
    UPS_KEYCLOAK_REALM_NOT_SERVED("KCK_UPS_002",
            "This server may not register the organization's Macs at the login server.", ExceptionCategory.UPS),
    UPS_KEYCLOAK_UNAVAILABLE("KCK_UPS_003",
            "The login server could not be reached. Try again later.", ExceptionCategory.UPS),
    UPS_KEYCLOAK_ANSWER_UNREADABLE("KCK_UPS_004",
            "The login server sent an answer that could not be read.", ExceptionCategory.UPS),
    // Thrown as 502: the login extension refuses the identity of one Mac (KeycloakConstant.MAC_REFUSAL_STATUSES),
    // so only that Mac waits while the other Macs are still served.
    UPS_KEYCLOAK_MAC_REFUSED("KCK_UPS_005",
            "The login server refused the registration token of one Mac.", ExceptionCategory.UPS);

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

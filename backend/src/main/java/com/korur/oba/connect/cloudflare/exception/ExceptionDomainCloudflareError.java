package com.korur.oba.connect.cloudflare.exception;

// 4. Internal
import com.korur.oba.dojo.exception.enums.ExceptionCategory;
import com.korur.oba.dojo.exception.enums.ExceptionDomainError;

/**
 * Domain-specific error codes for the Cloudflare connect domain (CFL).
 *
 * They answer the administrator's requests on the organization's one connection. No code names the team
 * domain or the AUD tag; the log line before each refusal names the connection.
 */
public enum ExceptionDomainCloudflareError implements ExceptionDomainError {

    // ── Not found (CFL_NOT) ─────────────────────────────────────────────────
    NOT_CLOUDFLARE_CONNECTION_FOUND("CFL_NOT_001", "Cloudflare connection not found.", ExceptionCategory.NOT),

    // ── State (CFL_STA) ─────────────────────────────────────────────────────
    STA_CLOUDFLARE_CONNECTION_EXISTS("CFL_STA_001",
            "This organization already has a Cloudflare connection.", ExceptionCategory.STA),
    // An Access application can decide only one organization, or a posture request would match two.
    STA_CLOUDFLARE_ACCESS_APPLICATION_TAKEN("CFL_STA_002",
            "This Cloudflare Access application is already connected.", ExceptionCategory.STA),
    // An admin who edited an older version would silently overwrite another admin's newer change.
    STA_CLOUDFLARE_CONNECTION_VERSION_OUTDATED("CFL_STA_003",
            "The Cloudflare connection was changed by someone else. Reload it and try again.",
            ExceptionCategory.STA);

    private final String code;
    private final String message;
    private final ExceptionCategory category;

    ExceptionDomainCloudflareError(String code, String message, ExceptionCategory category) {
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

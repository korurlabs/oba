package com.korur.oba.connect.apple.dto.response;

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.time.Instant;
import java.util.List;

// 4. Internal
import com.korur.oba.connect.apple.dto.AppleAcmeIdentifier;

/**
 * An ACME order object (RFC 8555 section 7.1.3).
 *
 * @param status         pending, ready, valid or invalid
 * @param expires        when the order stops being accepted
 * @param identifiers    the identifier ordered
 * @param authorizations the URL of its one authorization
 * @param finalizeUrl    the URL the certificate request is sent to, serialized as finalize
 * @param certificate    the certificate URL, only once the order is valid
 */
@Schema(description = "ACME order of a Mac identity certificate")
@JsonInclude(JsonInclude.Include.NON_NULL)
public record AppleAcmeOrderResponse(
        @Schema(description = "Order status", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "pending") String status,
        @Schema(description = "Expiry", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "2026-12-20T10:00:00Z") Instant expires,
        @Schema(description = "Identifiers ordered", requiredMode = Schema.RequiredMode.REQUIRED)
        List<AppleAcmeIdentifier> identifiers,
        @Schema(description = "Authorization URLs", requiredMode = Schema.RequiredMode.REQUIRED)
        List<String> authorizations,
        // finalize is the RFC 8555 member name but no legal record component name.
        @Schema(description = "Finalize URL", requiredMode = Schema.RequiredMode.REQUIRED)
        @JsonProperty("finalize") String finalizeUrl,
        @Schema(description = "Certificate URL, once the order is valid", nullable = true) String certificate) {
}

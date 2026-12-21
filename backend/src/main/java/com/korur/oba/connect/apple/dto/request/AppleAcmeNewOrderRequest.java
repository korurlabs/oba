package com.korur.oba.connect.apple.dto.request;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.connect.apple.dto.AppleAcmeIdentifier;

/**
 * The payload of a new-order request (RFC 8555 section 7.4). Validity dates a Mac may send are ignored:
 * the device CA decides the validity.
 *
 * @param identifiers the identifiers to certify, exactly one permanent-identifier
 */
@Schema(description = "Payload of an ACME new-order request")
public record AppleAcmeNewOrderRequest(
        @Schema(description = "Identifiers to certify", nullable = true) List<AppleAcmeIdentifier> identifiers) {
}

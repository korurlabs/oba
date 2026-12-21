package com.korur.oba.shrine.organization.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.shrine.organization.enums.OrganizationGuestEmailPolicy;

/**
 * The e-mail rule of an organization: the domains its members need and what its guests need, as
 * {@link com.korur.oba.shrine.organization.mapper.OrganizationMapper#toEmailPolicyResponse} reads it from the
 * organization.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 * @param allowedDomains the allowed domains in alphabetical order; empty when every domain is allowed
 * @param guestPolicy    what a guest's address must meet once domains are listed
 */
@Builder
@Schema(description = "E-mail rule of an organization")
public record OrganizationEmailPolicyResponse(

        // The domains members need, in alphabetical order.
        @ArraySchema(arraySchema = @Schema(description = "Allowed e-mail domains in alphabetical order; empty "
                + "when every domain is allowed", requiredMode = Schema.RequiredMode.REQUIRED),
                schema = @Schema(example = "korur.com"))
        List<String> allowedDomains,

        // What a guest's address must meet.
        @Schema(description = "What a guest's e-mail address must meet once domains are listed",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "ALLOWED_DOMAINS")
        OrganizationGuestEmailPolicy guestPolicy
) {
}

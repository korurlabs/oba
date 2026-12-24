package com.korur.oba.shrine.organization.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.shrine.organization.constant.OrganizationConstant;
import com.korur.oba.shrine.organization.enums.OrganizationGuestEmailPolicy;

/**
 * The new e-mail rule of an organization: the allowed domains and the guest policy. Validation requires both
 * fields, at most 20 domains, and each domain in lower case as a DNS name without the "@".
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 * @param allowedDomains the allowed domains in lower case, at most 20; empty allows every domain
 * @param guestPolicy    what a guest's address must meet once domains are listed
 */
@Schema(description = "E-mail rule update request")
public record OrganizationEmailPolicyUpdateRequest(

        // The domains members will need; an empty list lifts the rule.
        @ArraySchema(arraySchema = @Schema(description = "Allowed e-mail domains in lower case, each once; empty "
                + "allows every domain", requiredMode = Schema.RequiredMode.REQUIRED),
                schema = @Schema(example = "korur.com"), maxItems = OrganizationConstant.EMAIL_DOMAINS_MAX_SIZE)
        @NotNull(message = OrganizationConstant.EMAIL_DOMAINS_REQUIRED_MESSAGE)
        @Size(max = OrganizationConstant.EMAIL_DOMAINS_MAX_SIZE, message = OrganizationConstant.EMAIL_DOMAINS_SIZE_MESSAGE)
        List<@NotNull(message = OrganizationConstant.EMAIL_DOMAIN_REQUIRED_MESSAGE)
                @Pattern(regexp = OrganizationConstant.EMAIL_DOMAIN_PATTERN,
                        message = OrganizationConstant.EMAIL_DOMAIN_PATTERN_MESSAGE) String> allowedDomains,

        // What a guest's address must meet.
        @Schema(description = "What a guest's e-mail address must meet once domains are listed",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "ALLOWED_DOMAINS")
        @NotNull(message = OrganizationConstant.GUEST_POLICY_REQUIRED_MESSAGE)
        OrganizationGuestEmailPolicy guestPolicy
) {
}

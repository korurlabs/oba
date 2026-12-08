package com.korur.oba.shrine.keysequence.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.shrine.keysequence.constant.KeySequenceConstant;

/**
 * Purpose:
 * Carries the new key prefixes of an organization, the body of PUT /organizations/{organizationId}/key-sequences,
 * served by {@link com.korur.oba.shrine.keysequence.controller.KeySequenceController#updatePrefixes}.
 *
 * Bigger picture:
 * Only the kinds in the list change; a kind left out keeps its prefix. Each kind may appear once, which
 * {@link com.korur.oba.shrine.keysequence.validator.KeySequenceValidator#ensureKindsUnique} checks.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 * @param prefixes the new prefixes, one entry per kind, at least one
 */
@Schema(description = "Key prefixes update request")
public record KeySequencePrefixesUpdateRequest(

        // The prefixes to save, each kind at most once.
        @Schema(description = "Prefixes to save, each kind at most once; kinds left out keep their prefix",
                requiredMode = Schema.RequiredMode.REQUIRED)
        @NotEmpty(message = KeySequenceConstant.PREFIXES_REQUIRED_MESSAGE)
        List<@Valid @NotNull(message = KeySequenceConstant.PREFIX_ENTRY_REQUIRED_MESSAGE) KeySequencePrefixRequest>
                prefixes
) {
}

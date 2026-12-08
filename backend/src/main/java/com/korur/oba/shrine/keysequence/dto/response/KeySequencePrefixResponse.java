package com.korur.oba.shrine.keysequence.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK

// 4. Internal
import com.korur.oba.shrine.keysequence.enums.KeySequenceKind;

/**
 * Purpose:
 * Carries the key prefix in force for new items of one kind in an organization.
 *
 * Bigger picture:
 * Answered by the read and the update of the key prefixes, one entry per kind. A kind the organization never saved
 * answers its default prefix, so the client never has to know the defaults.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 * @param kind   the kind of item
 * @param prefix the prefix of new keys of the kind
 */
@Schema(description = "Key prefix of one kind")
public record KeySequencePrefixResponse(

        // The kind of item whose keys use the prefix.
        @Schema(description = "Kind of item whose keys use the prefix", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "POLICY")
        KeySequenceKind kind,

        // The prefix of the keys created from now on.
        @Schema(description = "Key prefix of new items of the kind", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "KPOL")
        String prefix
) {
}

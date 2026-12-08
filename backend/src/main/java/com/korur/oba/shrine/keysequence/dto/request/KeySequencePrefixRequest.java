package com.korur.oba.shrine.keysequence.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

// 3. Java SDK

// 4. Internal
import com.korur.oba.shrine.keysequence.constant.KeySequenceConstant;
import com.korur.oba.shrine.keysequence.enums.KeySequenceKind;

/**
 * Purpose:
 * Carries the new key prefix of one kind, an entry of {@link KeySequencePrefixesUpdateRequest}.
 *
 * Bigger picture:
 * The prefix names the keys of items created afterwards; existing keys keep their prefix and the numbering goes on.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 * @param kind   the kind whose prefix changes
 * @param prefix the new prefix
 */
@Schema(description = "Key prefix of one kind")
public record KeySequencePrefixRequest(

        // The kind whose prefix changes.
        @Schema(description = "Kind of item whose keys use the prefix", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "POLICY")
        @NotNull(message = KeySequenceConstant.KIND_REQUIRED_MESSAGE)
        KeySequenceKind kind,

        // The prefix of the keys created from now on, such as KPOL.
        @Schema(description = "Key prefix of new items of the kind, 2 to 10 upper-case letters and digits starting "
                + "with a letter", requiredMode = Schema.RequiredMode.REQUIRED, example = "KPOL")
        @NotBlank(message = KeySequenceConstant.PREFIX_REQUIRED_MESSAGE)
        @Pattern(regexp = KeySequenceConstant.PREFIX_PATTERN, message = KeySequenceConstant.PREFIX_PATTERN_MESSAGE)
        String prefix
) {
}

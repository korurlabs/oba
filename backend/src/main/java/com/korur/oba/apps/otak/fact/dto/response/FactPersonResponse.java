package com.korur.oba.apps.otak.fact.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.identity.enums.UserKind;

/**
 * Purpose:
 * Names a person or an agent behind a version of a fact: its owner, proposer, approver or retirer.
 *
 * Bigger picture:
 * Every member reads the facts list, and it also names people who left the organization. A user without a name
 * therefore has none here, and the email address is never shown instead. The kind tells a reader whether a person or
 * an agent acted. A version names four people, each with an id, a name and a kind. As flat fields they would be
 * twelve; as an object, a single null says at once that nobody is there.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-30
 * @updated 2026-12-30
 */
@Builder
@Schema(description = "Person or agent behind a fact version")
public record FactPersonResponse(
        @Schema(description = "User id", example = "1a2b3c4d-5e6f-4a7b-8c9d-0e1f2a3b4c5d")
        UUID id,
        @Schema(description = "First and last name, never the email address; null when the profile has no name or the "
                + "user is not found", nullable = true, example = "Sample Name")
        String name,
        @Schema(description = "Whether the user is a person or an agent; null when the user is not found",
                nullable = true, example = "HUMAN")
        UserKind kind
) {
}

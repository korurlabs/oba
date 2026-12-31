package com.korur.oba.apps.skills.duty.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK

// 4. Internal

/**
 * Purpose:
 * Carries the version of the duty that the person read before starting it.
 *
 * Bigger picture:
 * Whoever starts a duty approves its goal, so a duty that was changed after the person read it must not start.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-28
 * @updated 2026-12-28
 */
@Schema(description = "Duty start request")
public record DutyStartRequest(

        @Schema(description = "Version of the duty the person read", requiredMode = Schema.RequiredMode.REQUIRED, example = "3")
        long version
) {
}

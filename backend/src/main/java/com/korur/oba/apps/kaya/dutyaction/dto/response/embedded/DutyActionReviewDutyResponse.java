package com.korur.oba.apps.kaya.dutyaction.dto.response.embedded;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * Purpose:
 * The duty that an action is proposed for, as the reviewer agent reads it: the action is judged against its goal.
 *
 * Bigger picture:
 * A linked duty would usually be a summary response that {@link com.korur.oba.apps.kaya.duty.mapper.DutyMapper}
 * builds. This is its own record because only the reviewer needs the goal, and a shared summary would show it to
 * every reader.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-31
 * @updated 2026-12-31
 */
@Builder
@Schema(description = "The duty that an action is proposed for")
public record DutyActionReviewDutyResponse(
        @Schema(description = "Id", example = "7c1e4a90-52bd-4f36-9e08-a3d5b6c7f812")
        UUID id,

        @Schema(description = "Name", example = "Weekly campaign check")
        String name,

        @Schema(description = "What the duty is meant to achieve", example = "Keep the cost of each lead low.")
        String goal
) {
}

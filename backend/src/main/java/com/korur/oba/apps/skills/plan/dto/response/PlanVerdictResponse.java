package com.korur.oba.apps.skills.plan.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.plan.enums.PlanKind;
import com.korur.oba.apps.skills.plan.enums.PlanReviewState;

@Builder
@Schema(description = "A plan a session wrote, with the page where it is reviewed and where its verdict stands")
public record PlanVerdictResponse(
        @Schema(description = "The plan", example = "2b7e1c4d-5f6a-4b7c-8d9e-0f1a2b3c4d5e")
        UUID planId,

        @Schema(description = "SPEC or SESSION", example = "SESSION")
        PlanKind kind,

        @Schema(description = "The plan's page in the Skills web app",
                example = "https://skills.example.com/plans/2b7e1c4d-5f6a-4b7c-8d9e-0f1a2b3c4d5e")
        String planUrl,

        @Schema(description = "The plan's latest version, the one a verdict is given on", example = "2")
        int latestVersionNumber,

        @Schema(description = "OPEN while the plan waits for a verdict; APPROVED, CHANGES_REQUESTED or CLOSED once it "
                + "no longer does", example = "OPEN")
        PlanReviewState reviewState
) {
}

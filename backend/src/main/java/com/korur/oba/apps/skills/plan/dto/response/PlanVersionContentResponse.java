package com.korur.oba.apps.skills.plan.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK

// 4. Internal

@Builder
@Schema(description = "The content of one version of a plan")
public record PlanVersionContentResponse(
        @Schema(description = "Version number", example = "2")
        int number,

        @Schema(description = "The content as captured, at most 200000 characters")
        String content
) {
}

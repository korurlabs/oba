package com.korur.oba.apps.skills.review.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.apps.skills.validation.dto.embedded.Violation;
import com.korur.oba.apps.skills.version.dto.response.FileDiffResponse;
import com.korur.oba.apps.skills.version.dto.response.VersionResponse;

/**
 * A config change in review as the reviewer agent reads it before its decision: the version with its proposer, the
 * pack it changes, the rules an approval would refuse it for now, and every file it changes against its base.
 */
@Builder
@Schema(description = "A config change in review, as the reviewer agent reads it")
public record AgentChangeReviewResponse(
        @Schema(description = "The version: number, pack id, status, executableChange, reason, proposedBy and "
                + "proposedByName")
        VersionResponse version,

        @Schema(description = "The name of the pack the version changes", example = "org-pack")
        String packName,

        @Schema(description = "Rules the version breaks in the repositories that compose its pack, as an approval "
                + "would check them now; empty when it may pass")
        List<Violation> violations,

        @Schema(description = "Every file the version adds, removes or changes against its base, with a unified diff")
        List<FileDiffResponse> files
) {
}

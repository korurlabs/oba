package com.korur.oba.shrine.organization.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

// 3. Java SDK

// 4. Internal
import com.korur.oba.shrine.organization.constant.OrganizationConstant;

/**
 * Request to set or clear the GitHub login of a person in an organization. Null clears it.
 */
@Schema(description = "Organization member GitHub login update request")
public record OrganizationMemberGithubLoginUpdateRequest(
        @Schema(description = "The person's GitHub login as GitHub spells it: letters, digits and single dashes, "
                + "not starting or ending with a dash, at most 39 characters; null clears it", nullable = true,
                example = "octocat")
        @Size(min = 1, max = OrganizationConstant.GITHUB_LOGIN_MAX_LENGTH,
                message = "GitHub login must be between 1 and 39 characters")
        @Pattern(regexp = OrganizationConstant.GITHUB_LOGIN_PATTERN,
                message = "GitHub login must be 1 to 39 letters, digits and single dashes, and may not start or "
                        + "end with a dash")
        String githubLogin
) {
}

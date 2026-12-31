package com.korur.oba.apps.skills.release.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.skills.repository.dto.response.RepositoryResponse;

/**
 * A repository just connected to the organization and its first release. The release is never
 * null: a connect that would give the repository no release is refused and connects nothing.
 */
@Builder
@Schema(description = "A connected repository and its first release")
public record RepositoryCreateResponse(
        @Schema(description = "The connected repository, ACTIVE")
        RepositoryResponse repository,

        @Schema(description = "The first release, composed of the organization's required packs and the chosen ones")
        ReleaseResponse release
) {
}

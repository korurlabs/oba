package com.korur.oba.apps.skills.repository.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.dojo.annotation.NullOrNotBlank;
import com.korur.oba.apps.skills.release.constant.ReleaseConstant;
import com.korur.oba.apps.skills.release.dto.request.RepositoryPackItemRequest;
import com.korur.oba.apps.skills.repository.constant.RepositoryConstant;

@Schema(description = "A repository an OWNER connects to Skills by its git remote")
public record RepositoryCreateRequest(
        // The form of the remote is checked by the service, which normalises it; a remote it does
        // not accept answers 400 GEN_API_001 without echoing the remote, which may carry a token.
        @Schema(description = "Git remote of the repository, HTTPS or SSH; credentials in it are dropped",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "git@github.com:korurlabs/kara.git")
        @NotBlank(message = RepositoryConstant.REMOTE_URL_REQUIRED_MESSAGE)
        @Size(max = RepositoryConstant.REMOTE_URL_MAX_LENGTH, message = RepositoryConstant.REMOTE_URL_SIZE_MESSAGE)
        String remoteUrl,

        @Schema(description = "Display name, trimmed; null uses the last path segment of the remote",
                nullable = true, example = "kara")
        @NullOrNotBlank(message = RepositoryConstant.NAME_BLANK_MESSAGE)
        @Size(max = RepositoryConstant.NAME_MAX_LENGTH, message = RepositoryConstant.NAME_SIZE_MESSAGE)
        String name,

        // The repository's own packs, composed after the required ones; they let an organization
        // without a required pack connect a repository that still gets a first release.
        @Schema(description = "The repository's own packs in display order, 0 to 50, each at the root or in a folder; "
                + "null or empty composes the required packs only", nullable = true)
        @Size(max = ReleaseConstant.PACKS_MAX)
        List<@NotNull @Valid RepositoryPackItemRequest> packs
) {
}

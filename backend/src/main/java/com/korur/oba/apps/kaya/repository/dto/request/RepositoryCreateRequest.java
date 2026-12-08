package com.korur.oba.apps.kaya.repository.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// 3. Java SDK

// 4. Internal
import com.korur.oba.dojo.annotation.NullOrNotBlank;
import com.korur.oba.apps.kaya.repository.constant.RepositoryConstant;

@Schema(description = "A repository an OWNER connects to Kaya by its git remote")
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
        String name
) {
}

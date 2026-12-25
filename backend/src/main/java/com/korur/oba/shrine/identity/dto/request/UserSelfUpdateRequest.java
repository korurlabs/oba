package com.korur.oba.shrine.identity.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;

// 3. Java SDK
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.identity.dto.request.embedded.UserProfileEmbeddedUpdateRequest;

/**
 * Update of the caller's own account. It has no roles field, so an account holder
 * cannot grant themself a platform role; roles change only through the
 * administrator update. It has no email field either: the email address comes from
 * the sign-in only. An email or roles value in the JSON body is ignored, so a client
 * that sends the whole account back can still save.
 */
@Schema(description = "Own user update request")
public record UserSelfUpdateRequest(

        @Schema(description = "User profile", nullable = true)
        @Valid
        UserProfileEmbeddedUpdateRequest profile,

        @Schema(description = "Default organization ID. Null or absent keeps the current default", nullable = true,
                example = "3fa85f64-5717-4562-b3fc-2c963f66afa6")
        UUID defaultOrganizationId,

        @Schema(description = "User preferences (opaque JSON)", nullable = true)
        Map<String, Object> userPreferences
) {
}

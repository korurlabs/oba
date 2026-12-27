package com.korur.oba.apps.otak.fact.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

// 3. Java SDK
import java.time.LocalDate;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.otak.fact.constant.FactConstant;
import com.korur.oba.apps.otak.fact.enums.FactVisibility;

/**
 * Proposes a version of a fact. Values are stored as sent, so a person approves exactly what was proposed.
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-27
 */
@Schema(description = "Fact create request")
public record FactCreateRequest(

        @Schema(description = "Key of the fact, unique within the organization",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "SAMPLE-KEY-A")
        @NotNull(message = FactConstant.KEY_REQUIRED_MESSAGE)
        @Size(max = FactConstant.KEY_MAX_LENGTH, message = FactConstant.KEY_SIZE_MESSAGE)
        @Pattern(regexp = FactConstant.KEY_PATTERN, message = FactConstant.KEY_PATTERN_MESSAGE)
        String key,

        @Schema(description = "What the fact says, plain text",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "Sample text")
        @NotBlank(message = FactConstant.TEXT_REQUIRED_MESSAGE)
        @Size(max = FactConstant.TEXT_MAX_LENGTH, message = FactConstant.TEXT_SIZE_MESSAGE)
        @Pattern(regexp = FactConstant.VISIBLE_TEXT_PATTERN, message = FactConstant.VISIBLE_TEXT_MESSAGE)
        String text,

        @Schema(description = "Where the text comes from, so that a reader can check it",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "Sample source")
        @NotBlank(message = FactConstant.SOURCE_REQUIRED_MESSAGE)
        @Size(max = FactConstant.SOURCE_MAX_LENGTH, message = FactConstant.SOURCE_SIZE_MESSAGE)
        @Pattern(regexp = FactConstant.VISIBLE_TEXT_PATTERN, message = FactConstant.VISIBLE_TEXT_MESSAGE)
        String source,

        @Schema(description = "Last day the version holds (YYYY-MM-DD), a day in UTC; not before today",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "2027-12-31")
        @NotNull(message = FactConstant.END_DATE_REQUIRED_MESSAGE)
        LocalDate endDate,

        @Schema(description = "Who may be told the fact",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "INTERNAL")
        @NotNull(message = FactConstant.VISIBILITY_REQUIRED_MESSAGE)
        FactVisibility visibility,

        @Schema(description = "User who looks after the content, an active person of the organization",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "8a1d3c5e-2b4f-4e6a-9c7d-1f2e3a4b5c6d")
        @NotNull(message = FactConstant.OWNER_REQUIRED_MESSAGE)
        UUID ownerUserId
) {
}

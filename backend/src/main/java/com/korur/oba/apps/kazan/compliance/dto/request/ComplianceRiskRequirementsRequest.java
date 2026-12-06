package com.korur.oba.apps.kazan.compliance.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceFrameworkConstant;
import com.korur.oba.apps.kazan.compliance.constant.ComplianceRiskConstant;

/**
 * Request payload for replacing a risk's links to the requirements of one
 * framework. Links to other frameworks stay; an empty list unlinks the framework;
 * duplicate IDs collapse.
 */
@Schema(description = "Risk requirements request")
public record ComplianceRiskRequirementsRequest(

        @Schema(description = "Key of the framework whose links are replaced, case ignored", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "ISO27001:2022")
        @NotBlank(message = ComplianceFrameworkConstant.FRAMEWORK_KEY_REQUIRED_MESSAGE)
        @Size(max = ComplianceFrameworkConstant.FRAMEWORK_KEY_MAX_LENGTH,
                message = ComplianceFrameworkConstant.FRAMEWORK_KEY_SIZE_MESSAGE)
        String frameworkKey,

        @Schema(description = "IDs of the framework's requirements the risk relates to; may be empty",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "[\"3f6c1d2e-8a4b-4c5d-9e0f-1a2b3c4d5e6f\"]")
        @NotNull(message = ComplianceFrameworkConstant.REQUIREMENT_IDS_REQUIRED_MESSAGE)
        @Size(max = ComplianceRiskConstant.LINK_IDS_MAX_SIZE, message = ComplianceRiskConstant.LINK_IDS_SIZE_MESSAGE)
        List<@NotNull(message = ComplianceFrameworkConstant.REQUIREMENT_ID_REQUIRED_MESSAGE) UUID> requirementIds
) {
}

package com.korur.oba.apps.kazan.compliance.controller;

// 1. Framework-level
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// 2. Third-party
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.controller.ComplianceSettingControllerLogConstant;
import com.korur.oba.apps.kazan.compliance.constant.controller.ComplianceSettingControllerResponseConstant;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceSettingUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceSettingResponse;
import com.korur.oba.apps.kazan.compliance.service.ComplianceSettingQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceSettingService;
import com.korur.oba.dojo.constant.CommonConstant;
import com.korur.oba.dojo.dto.CustomResponse;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.annotation.GetUser;
import com.korur.oba.dojo.security.annotation.RequiredUserAccess;
import com.korur.oba.dojo.util.ResponseUtil;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * Purpose:
 * Serves an organization's compliance settings: the key prefix of new controls.
 *
 * Bigger picture:
 * Members read it, because the clients show it beside the keys; only admins change
 * it, because it names every key handed out afterwards. Reads go to
 * {@link ComplianceSettingQueryService}, the change to {@link ComplianceSettingService}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-11-29
 * @updated 2026-12-06
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/kazan/compliance/settings")
@Tag(name = "Compliance settings", description = "Control key prefix of an organization's compliance controls")
public class ComplianceSettingController {

    // Tags every log line of this controller with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceSettingController.class);

    // Saves a new key prefix.
    private final ComplianceSettingService complianceSettingService;

    // Reads the settings, or the defaults when none were saved.
    private final ComplianceSettingQueryService complianceSettingQueryService;

    // Records the start and end of each request with the caller's context.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Returns the organization's compliance settings, with the default prefix when
     * none were saved.
     *
     * Bigger picture:
     * The clients show the prefix beside the control keys and in the settings form.
     * The work is done by {@link ComplianceSettingQueryService#getComplianceSetting}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-29
     * @updated 2026-12-06
     * @param organizationId the organization whose settings are read
     * @return the settings, wrapped in the standard response
     */
    @GetMapping
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Get compliance settings", description = "The key prefix of new controls; KCTL when the "
            + "organization has saved none")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "GUEST role (ORG_SEC_003), no access to Kazan "
                    + "(APP_SEC_001), not a member, or membership or organization disabled (ORG_SEC_001, "
                    + "ORG_SEC_005)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ComplianceSettingResponse>> getComplianceSetting(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceSettingControllerLogConstant.COMPLIANCE_SETTING_GET_REQUEST);

        ComplianceSettingResponse response = complianceSettingQueryService.getComplianceSetting(organizationId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceSettingControllerLogConstant.COMPLIANCE_SETTING_GET_COMPLETED);

        return ResponseUtil.ok(ComplianceSettingControllerResponseConstant.RESPONSE_COMPLIANCE_SETTING_RETRIEVED,
                response);
    }

    /**
     * Purpose:
     * Sets the key prefix of new controls; existing keys keep theirs.
     *
     * Bigger picture:
     * Keys are permanent, so a new prefix only names controls created afterwards and
     * the numbering goes on; organization admins only. The work is done by
     * {@link ComplianceSettingService#updateComplianceSetting}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-29
     * @updated 2026-12-06
     * @param user the admin who makes the change
     * @param organizationId the organization whose settings change
     * @param request the new key prefix
     * @return the saved settings, wrapped in the standard response
     */
    @PutMapping
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Update compliance settings", description = "Sets the key prefix of new controls; existing "
            + "keys keep theirs and the numbering goes on. Organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Below ADMIN (ORG_SEC_003), no access to Kazan "
                    + "(APP_SEC_001), not a member, or membership or organization disabled (ORG_SEC_001, "
                    + "ORG_SEC_005)"),
            @ApiResponse(responseCode = "422", description = "Missing prefix, or not an upper-case letter followed "
                    + "by 1 to 9 upper-case letters or digits (GEN_VAL_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ComplianceSettingResponse>> updateComplianceSetting(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @RequestBody @Valid ComplianceSettingUpdateRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceSettingControllerLogConstant.COMPLIANCE_SETTING_UPDATE_REQUEST);

        ComplianceSettingResponse response = complianceSettingService.updateComplianceSetting(user, organizationId,
                request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ComplianceSettingControllerLogConstant.COMPLIANCE_SETTING_UPDATE_COMPLETED);

        return ResponseUtil.ok(ComplianceSettingControllerResponseConstant.RESPONSE_COMPLIANCE_SETTING_UPDATED,
                response);
    }
}

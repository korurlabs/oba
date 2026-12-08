package com.korur.oba.apps.kazan.compliance.controller;

// 1. Framework-level
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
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
import lombok.RequiredArgsConstructor;

import jakarta.validation.Valid;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.controller.CompliancePlaybookControllerLogConstant;
import com.korur.oba.apps.kazan.compliance.constant.controller.CompliancePlaybookControllerResponseConstant;
import com.korur.oba.apps.kazan.compliance.dto.request.CompliancePlaybookCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.CompliancePlaybookQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.CompliancePlaybookUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.CompliancePlaybookDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.CompliancePlaybookListResponse;
import com.korur.oba.apps.kazan.compliance.service.CompliancePlaybookQueryService;
import com.korur.oba.apps.kazan.compliance.service.CompliancePlaybookService;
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
 * The playbook endpoints: list, read, create, update and delete the step-by-step guides an agent performs in a drill.
 *
 * Bigger picture:
 * Members and above read, admins write, as for the risk register; guests are refused by the access interceptor. The
 * organization comes from the X-Organization-ID header. The controller logs and delegates; every rule lives in the
 * playbook services and validator.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/kazan/compliance/playbooks")
@Tag(name = "Compliance playbooks", description = "Step-by-step guides an agent performs in a drill")
public class CompliancePlaybookController {

    // Tags every log line of this controller with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(CompliancePlaybookController.class);

    // Writes the playbooks.
    private final CompliancePlaybookService playbookService;

    // Reads the playbooks and builds their responses.
    private final CompliancePlaybookQueryService playbookQueryService;

    // Records the start and end of each request with the caller's context.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Lists the playbooks of the organization.
     *
     * Bigger picture:
     * Unpaged, by number unless sortBy says otherwise; key looks one playbook up.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param query          the search, key and sort
     * @return the playbooks
     */
    @GetMapping
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "List playbooks", description = "Every playbook of the organization with its step count, "
            + "by number unless sortBy (key, title, updatedAt) says otherwise. Optional filters, combined: search "
            + "matches the key or the title, partial and case ignored; key keeps the one playbook with exactly that "
            + "key, case ignored")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "A guest of the organization (ORG_SEC_003), "
                    + "no access to Kazan (APP_SEC_001), not a member of it, or membership or "
                    + "organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "422", description = "A filter too long or an unknown sortBy (GEN_VAL_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<List<CompliancePlaybookListResponse>>> listPlaybooks(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Valid @ModelAttribute @ParameterObject CompliancePlaybookQueryRequest query) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                CompliancePlaybookControllerLogConstant.PLAYBOOK_LIST_REQUEST);

        List<CompliancePlaybookListResponse> response = playbookQueryService.listPlaybooks(organizationId, query);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                CompliancePlaybookControllerLogConstant.PLAYBOOK_LIST_COMPLETED);

        return ResponseUtil.ok(CompliancePlaybookControllerResponseConstant.RESPONSE_PLAYBOOK_LIST_RETRIEVED, response);
    }

    /**
     * Purpose:
     * Returns one playbook with its steps and version.
     *
     * Bigger picture:
     * The version is what an update sends back.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param playbookId     the playbook ID
     * @return the playbook
     */
    @GetMapping("/{playbookId}")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Get playbook", description = "One playbook with its steps in order and its version")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "A guest of the organization (ORG_SEC_003), "
                    + "no access to Kazan (APP_SEC_001), not a member of it, or membership or "
                    + "organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Playbook not found, deleted or of another "
                    + "organization (KAZ_NOT_030)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<CompliancePlaybookDetailResponse>> getPlaybook(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID playbookId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                CompliancePlaybookControllerLogConstant.PLAYBOOK_GET_REQUEST);

        CompliancePlaybookDetailResponse response = playbookQueryService.getPlaybook(organizationId, playbookId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                CompliancePlaybookControllerLogConstant.PLAYBOOK_GET_COMPLETED);

        return ResponseUtil.ok(CompliancePlaybookControllerResponseConstant.RESPONSE_PLAYBOOK_RETRIEVED, response);
    }

    /**
     * Purpose:
     * Creates a playbook with the next number and the playbook key prefix in force.
     *
     * Bigger picture:
     * Organization admins only.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param user           the admin who creates it
     * @param organizationId the organization of the request
     * @param request        the title, description and steps
     * @return the stored playbook, 201
     */
    @PostMapping
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Create playbook", description = "Adds a playbook with 1 to 50 steps, the next number "
            + "and the playbook key prefix in force (KPBK-01); organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Resource created successfully"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), "
                    + "no access to Kazan (APP_SEC_001), not a member of it, or membership or "
                    + "organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "422", description = "Invalid request (GEN_VAL_001), such as a blank "
                    + "title, no steps, more than 50 steps or a step without title, instructions or expected outcome"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<CompliancePlaybookDetailResponse>> createPlaybook(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @RequestBody @Valid CompliancePlaybookCreateRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                CompliancePlaybookControllerLogConstant.PLAYBOOK_CREATE_REQUEST);

        CompliancePlaybookDetailResponse response = playbookService.createPlaybook(user, organizationId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                CompliancePlaybookControllerLogConstant.PLAYBOOK_CREATE_COMPLETED);

        return ResponseUtil.created(CompliancePlaybookControllerResponseConstant.RESPONSE_PLAYBOOK_CREATED, response);
    }

    /**
     * Purpose:
     * Replaces the title, description and steps of a playbook.
     *
     * Bigger picture:
     * A full update based on the version the client read; organization admins only.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param user           the admin who edits it
     * @param organizationId the organization of the request
     * @param playbookId     the playbook ID
     * @param request        the new state and the version read
     * @return the saved playbook
     */
    @PutMapping("/{playbookId}")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Update playbook", description = "Replaces the title, description and steps of a "
            + "playbook with the rules of a create; a null description clears it. The body carries the version "
            + "read. Drill runs already started keep their own copy of the steps; organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), "
                    + "no access to Kazan (APP_SEC_001), not a member of it, or membership or "
                    + "organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Playbook not found, deleted or of another "
                    + "organization (KAZ_NOT_030)"),
            @ApiResponse(responseCode = "409", description = "The playbook changed since the client read it "
                    + "(KAZ_STA_035, error values carry the stored version)"),
            @ApiResponse(responseCode = "422", description = "Invalid request (GEN_VAL_001), such as no version, "
                    + "a blank title or no steps"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<CompliancePlaybookDetailResponse>> updatePlaybook(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID playbookId,
            @RequestBody @Valid CompliancePlaybookUpdateRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                CompliancePlaybookControllerLogConstant.PLAYBOOK_UPDATE_REQUEST);

        CompliancePlaybookDetailResponse response = playbookService.updatePlaybook(user, organizationId, playbookId,
                request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                CompliancePlaybookControllerLogConstant.PLAYBOOK_UPDATE_COMPLETED);

        return ResponseUtil.ok(CompliancePlaybookControllerResponseConstant.RESPONSE_PLAYBOOK_UPDATED, response);
    }

    /**
     * Purpose:
     * Soft deletes a playbook no drill and no vulnerability uses.
     *
     * Bigger picture:
     * The number and key are never reused; organization admins only.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param user           the admin who deletes it
     * @param organizationId the organization of the request
     * @param playbookId     the playbook ID
     * @return an empty 204
     */
    @DeleteMapping("/{playbookId}")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Delete playbook", description = "Soft deletes a playbook: it is no longer returned, and "
            + "its number and key are never reused. Refused while a drill or a live vulnerability uses it; "
            + "organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "204", description = "Deleted"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), "
                    + "no access to Kazan (APP_SEC_001), not a member of it, or membership or "
                    + "organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Playbook not found, deleted or of another "
                    + "organization (KAZ_NOT_030)"),
            @ApiResponse(responseCode = "409", description = "Drills or vulnerabilities use the playbook "
                    + "(KAZ_STA_036, error values drillKeys and vulnerabilityKeys name them)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<Void>> deletePlaybook(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID playbookId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                CompliancePlaybookControllerLogConstant.PLAYBOOK_DELETE_REQUEST);

        playbookService.deletePlaybook(user, organizationId, playbookId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                CompliancePlaybookControllerLogConstant.PLAYBOOK_DELETE_COMPLETED);

        return ResponseUtil.noContent();
    }
}

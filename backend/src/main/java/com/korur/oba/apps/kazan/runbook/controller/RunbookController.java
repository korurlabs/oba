package com.korur.oba.apps.kazan.runbook.controller;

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
import com.korur.oba.apps.kazan.runbook.constant.controller.RunbookControllerLogConstant;
import com.korur.oba.apps.kazan.runbook.constant.controller.RunbookControllerResponseConstant;
import com.korur.oba.apps.kazan.runbook.dto.request.RunbookCreateRequest;
import com.korur.oba.apps.kazan.runbook.dto.request.RunbookQueryRequest;
import com.korur.oba.apps.kazan.runbook.dto.request.RunbookUpdateRequest;
import com.korur.oba.apps.kazan.runbook.dto.response.RunbookDetailResponse;
import com.korur.oba.apps.kazan.runbook.dto.response.RunbookListResponse;
import com.korur.oba.apps.kazan.runbook.service.RunbookQueryService;
import com.korur.oba.apps.kazan.runbook.service.RunbookService;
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
 * The runbook endpoints: list, read, create, update and delete the step-by-step guides an agent performs on a
 * drill ticket.
 *
 * Bigger picture:
 * Members and above read, admins write, as for the risk register; guests are refused by the access interceptor. The
 * organization comes from the X-Organization-ID header. The controller logs and delegates; every rule lives in the
 * runbook services and validator.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/kazan/runbooks")
@Tag(name = "Runbooks", description = "Step-by-step guides an agent performs on a drill ticket")
public class RunbookController {

    // Tags every log line of this controller with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(RunbookController.class);

    // Writes the runbooks.
    private final RunbookService runbookService;

    // Reads the runbooks and builds their responses.
    private final RunbookQueryService runbookQueryService;

    // Records the start and end of each request with the caller's context.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Lists the runbooks of the organization.
     *
     * Bigger picture:
     * Unpaged, by number unless sortBy says otherwise; key looks one runbook up. A control or an asset screen lists
     * the runbooks behind it through controlId or assetId.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-17
     * @param organizationId the organization of the request
     * @param query          the search, key, control and asset filters and the sort
     * @return the runbooks
     */
    @GetMapping
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "List runbooks", description = "Every runbook of the organization with its step count, "
            + "by number unless sortBy (key, title, updatedAt) says otherwise. Optional filters, combined: search "
            + "matches the key or the title, partial and case ignored; key keeps the one runbook with exactly that "
            + "key, case ignored; controlId keeps the runbooks that carry out that control; assetId keeps the "
            + "runbooks that act on that asset")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "A guest of the organization (ORG_SEC_003), "
                    + "no access to Kazan (APP_SEC_001), not a member of it, or membership or "
                    + "organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "422", description = "A filter too long or an unknown sortBy (GEN_VAL_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<List<RunbookListResponse>>> listRunbooks(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Valid @ModelAttribute @ParameterObject RunbookQueryRequest query) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                RunbookControllerLogConstant.RUNBOOK_LIST_REQUEST);

        List<RunbookListResponse> response = runbookQueryService.listRunbooks(organizationId, query);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                RunbookControllerLogConstant.RUNBOOK_LIST_COMPLETED);

        return ResponseUtil.ok(RunbookControllerResponseConstant.RESPONSE_RUNBOOK_LIST_RETRIEVED, response);
    }

    /**
     * Purpose:
     * Returns one runbook with its steps and version.
     *
     * Bigger picture:
     * The version is what an update sends back.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param runbookId      the runbook ID
     * @return the runbook
     */
    @GetMapping("/{runbookId}")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Get runbook", description = "One runbook with its steps in order and its version")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "A guest of the organization (ORG_SEC_003), "
                    + "no access to Kazan (APP_SEC_001), not a member of it, or membership or "
                    + "organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Runbook not found, deleted or of another "
                    + "organization (KAZ_NOT_032)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<RunbookDetailResponse>> getRunbook(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID runbookId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                RunbookControllerLogConstant.RUNBOOK_GET_REQUEST);

        RunbookDetailResponse response = runbookQueryService.getRunbook(organizationId, runbookId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                RunbookControllerLogConstant.RUNBOOK_GET_COMPLETED);

        return ResponseUtil.ok(RunbookControllerResponseConstant.RESPONSE_RUNBOOK_RETRIEVED, response);
    }

    /**
     * Purpose:
     * Creates a runbook with the next number and the runbook key prefix in force.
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
     * @return the stored runbook, 201
     */
    @PostMapping
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Create runbook", description = "Adds a runbook with 1 to 50 steps, the next number "
            + "and the runbook key prefix in force (KRBK-01); organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Resource created successfully"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), "
                    + "no access to Kazan (APP_SEC_001), not a member of it, or membership or "
                    + "organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "422", description = "Invalid request (GEN_VAL_001), such as a blank "
                    + "title, no steps, more than 50 steps or a step without title, instructions or expected outcome, "
                    + "or no controlIds or assetIds; a control of another organization (KAZ_VAL_106) or an asset that "
                    + "is no active inventory asset of the organization (KAZ_VAL_107), error values name the IDs"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<RunbookDetailResponse>> createRunbook(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @RequestBody @Valid RunbookCreateRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                RunbookControllerLogConstant.RUNBOOK_CREATE_REQUEST);

        RunbookDetailResponse response = runbookService.createRunbook(user, organizationId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                RunbookControllerLogConstant.RUNBOOK_CREATE_COMPLETED);

        return ResponseUtil.created(RunbookControllerResponseConstant.RESPONSE_RUNBOOK_CREATED, response);
    }

    /**
     * Purpose:
     * Replaces the title, description and steps of a runbook.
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
     * @param runbookId      the runbook ID
     * @param request        the new state and the version read
     * @return the saved runbook
     */
    @PutMapping("/{runbookId}")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Update runbook", description = "Replaces the title, description and steps of a "
            + "runbook with the rules of a create; a null description clears it. The body carries the version "
            + "read. An agent reads the steps when it works a drill ticket, so the edit reaches every drill "
            + "ticket not yet worked; organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), "
                    + "no access to Kazan (APP_SEC_001), not a member of it, or membership or "
                    + "organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Runbook not found, deleted or of another "
                    + "organization (KAZ_NOT_032)"),
            @ApiResponse(responseCode = "409", description = "The runbook changed since the client read it "
                    + "(KAZ_STA_037, error values carry the stored version)"),
            @ApiResponse(responseCode = "422", description = "Invalid request (GEN_VAL_001), such as no version, "
                    + "a blank title, no steps, or no controlIds or assetIds; a control of another organization "
                    + "(KAZ_VAL_106) or a new asset that is no active inventory asset of the organization "
                    + "(KAZ_VAL_107), error values name the IDs"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<RunbookDetailResponse>> updateRunbook(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID runbookId,
            @RequestBody @Valid RunbookUpdateRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                RunbookControllerLogConstant.RUNBOOK_UPDATE_REQUEST);

        RunbookDetailResponse response = runbookService.updateRunbook(user, organizationId, runbookId,
                request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                RunbookControllerLogConstant.RUNBOOK_UPDATE_COMPLETED);

        return ResponseUtil.ok(RunbookControllerResponseConstant.RESPONSE_RUNBOOK_UPDATED, response);
    }

    /**
     * Purpose:
     * Soft deletes a runbook that no open drill ticket, vulnerability or playbook uses.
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
     * @param runbookId      the runbook ID
     * @return an empty 204
     */
    @DeleteMapping("/{runbookId}")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Delete runbook", description = "Soft deletes a runbook: it is no longer returned, and "
            + "its number and key are never reused. Refused while a drill ticket that is not DONE, a live "
            + "vulnerability or a live playbook uses it; "
            + "organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "204", description = "Deleted"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), "
                    + "no access to Kazan (APP_SEC_001), not a member of it, or membership or "
                    + "organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Runbook not found, deleted or of another "
                    + "organization (KAZ_NOT_032)"),
            @ApiResponse(responseCode = "409", description = "Open drill tickets, vulnerabilities or playbooks use "
                    + "the runbook (KAZ_STA_040, error values ticketKeys, vulnerabilityKeys and playbookKeys name "
                    + "them)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<Void>> deleteRunbook(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID runbookId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                RunbookControllerLogConstant.RUNBOOK_DELETE_REQUEST);

        runbookService.deleteRunbook(user, organizationId, runbookId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                RunbookControllerLogConstant.RUNBOOK_DELETE_COMPLETED);

        return ResponseUtil.noContent();
    }
}

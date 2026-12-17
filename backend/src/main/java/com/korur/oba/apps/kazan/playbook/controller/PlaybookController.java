package com.korur.oba.apps.kazan.playbook.controller;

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
import com.korur.oba.apps.kazan.playbook.constant.controller.PlaybookControllerLogConstant;
import com.korur.oba.apps.kazan.playbook.constant.controller.PlaybookControllerResponseConstant;
import com.korur.oba.apps.kazan.playbook.dto.request.PlaybookCreateRequest;
import com.korur.oba.apps.kazan.playbook.dto.request.PlaybookQueryRequest;
import com.korur.oba.apps.kazan.playbook.dto.request.PlaybookUpdateRequest;
import com.korur.oba.apps.kazan.playbook.dto.response.PlaybookDetailResponse;
import com.korur.oba.apps.kazan.playbook.dto.response.PlaybookListResponse;
import com.korur.oba.apps.kazan.playbook.service.PlaybookQueryService;
import com.korur.oba.apps.kazan.playbook.service.PlaybookService;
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
 * The playbook endpoints: list, read, create, update and delete the responses to a scenario, each a set of
 * runbooks from which the agent picks the ones that apply and their order.
 *
 * Bigger picture:
 * Members and above read, admins write, as for the risk register; guests are refused by the access interceptor. The
 * organization comes from the X-Organization-ID header. The controller logs and delegates; every rule lives in the
 * playbook services and validator.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-09
 * @updated 2026-12-09
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/kazan/playbooks")
@Tag(name = "Playbooks", description = "Responses to a scenario: a set of runbooks from which the agent picks the "
        + "ones that apply and their order")
public class PlaybookController {

    // Tags every log line of this controller with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(PlaybookController.class);

    // Writes the playbooks.
    private final PlaybookService playbookService;

    // Reads the playbooks and builds their responses.
    private final PlaybookQueryService playbookQueryService;

    // Records the start and end of each request with the caller's context.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Lists the playbooks of the organization.
     *
     * Bigger picture:
     * Unpaged, by number unless sortBy says otherwise; key looks one playbook up. A control screen lists the
     * playbooks behind it through controlId.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-17
     * @param organizationId the organization of the request
     * @param query          the search, key and control filters and the sort
     * @return the playbooks
     */
    @GetMapping
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "List playbooks", description = "Every playbook of the organization with its runbook count, "
            + "by number unless sortBy (key, title, updatedAt) says otherwise. Optional filters, combined: search "
            + "matches the key or the title, partial and case ignored; key keeps the one playbook with exactly that "
            + "key, case ignored; controlId keeps the playbooks that carry out that control")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "A guest of the organization (ORG_SEC_003), "
                    + "no access to Kazan (APP_SEC_001), not a member of it, or membership or "
                    + "organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "422", description = "A filter too long or an unknown sortBy (GEN_VAL_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<List<PlaybookListResponse>>> listPlaybooks(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Valid @ModelAttribute @ParameterObject PlaybookQueryRequest query) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                PlaybookControllerLogConstant.PLAYBOOK_LIST_REQUEST);

        List<PlaybookListResponse> response = playbookQueryService.listPlaybooks(organizationId, query);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                PlaybookControllerLogConstant.PLAYBOOK_LIST_COMPLETED);

        return ResponseUtil.ok(PlaybookControllerResponseConstant.RESPONSE_PLAYBOOK_LIST_RETRIEVED, response);
    }

    /**
     * Purpose:
     * Returns one playbook with its runbooks and version.
     *
     * Bigger picture:
     * The version is what an update sends back.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param organizationId the organization of the request
     * @param playbookId     the playbook ID
     * @return the playbook
     */
    @GetMapping("/{playbookId}")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Get playbook", description = "One playbook with its runbooks by runbook number, "
            + "each with its ID, key and title, and its version; the agent picks which apply and their order")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "A guest of the organization (ORG_SEC_003), "
                    + "no access to Kazan (APP_SEC_001), not a member of it, or membership or "
                    + "organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Playbook not found, deleted or of another "
                    + "organization (KAZ_NOT_033)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<PlaybookDetailResponse>> getPlaybook(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID playbookId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                PlaybookControllerLogConstant.PLAYBOOK_GET_REQUEST);

        PlaybookDetailResponse response = playbookQueryService.getPlaybook(organizationId, playbookId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                PlaybookControllerLogConstant.PLAYBOOK_GET_COMPLETED);

        return ResponseUtil.ok(PlaybookControllerResponseConstant.RESPONSE_PLAYBOOK_RETRIEVED, response);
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
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param user           the admin who creates it
     * @param organizationId the organization of the request
     * @param request        the title, description and runbook IDs
     * @return the stored playbook, 201
     */
    @PostMapping
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Create playbook", description = "Adds a playbook with 1 to 20 runbooks, each once, "
            + "the next number and the playbook key prefix in force (KPBK-01); the agent picks which runbooks apply "
            + "and their order; organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Resource created successfully"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), "
                    + "no access to Kazan (APP_SEC_001), not a member of it, or membership or "
                    + "organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "422", description = "Invalid request (GEN_VAL_001), such as a blank "
                    + "title, no runbook IDs, more than 20, a null ID, or a runbook named twice (error values "
                    + "runbookIds name them), or no controlIds; a runbook that is no live runbook of the organization "
                    + "(KAZ_VAL_095, error values runbookIds name them); a control of another organization "
                    + "(KAZ_VAL_108, error values controlIds name them)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<PlaybookDetailResponse>> createPlaybook(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @RequestBody @Valid PlaybookCreateRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                PlaybookControllerLogConstant.PLAYBOOK_CREATE_REQUEST);

        PlaybookDetailResponse response = playbookService.createPlaybook(user, organizationId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                PlaybookControllerLogConstant.PLAYBOOK_CREATE_COMPLETED);

        return ResponseUtil.created(PlaybookControllerResponseConstant.RESPONSE_PLAYBOOK_CREATED, response);
    }

    /**
     * Purpose:
     * Replaces the title, description and runbook set of a playbook.
     *
     * Bigger picture:
     * A full update based on the version the client read; organization admins only.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param user           the admin who edits it
     * @param organizationId the organization of the request
     * @param playbookId     the playbook ID
     * @param request        the new state and the version read
     * @return the saved playbook
     */
    @PutMapping("/{playbookId}")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Update playbook", description = "Replaces the title, description and runbooks of "
            + "a playbook with the rules of a create; a null description clears it and the runbook IDs become the "
            + "whole new set. The body carries the version read. An agent reads the playbook when it works a ticket, so the edit reaches every ticket not yet "
            + "worked; organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), "
                    + "no access to Kazan (APP_SEC_001), not a member of it, or membership or "
                    + "organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Playbook not found, deleted or of another "
                    + "organization (KAZ_NOT_033)"),
            @ApiResponse(responseCode = "409", description = "The playbook changed since the client read it "
                    + "(KAZ_STA_041, error values carry the stored version)"),
            @ApiResponse(responseCode = "422", description = "Invalid request (GEN_VAL_001), such as no version, "
                    + "a blank title, no runbook IDs or a runbook named twice (error values runbookIds name them); a "
                    + "runbook that is no live runbook of the organization (KAZ_VAL_095, error values runbookIds name "
                    + "them), no controlIds, or a control of another organization (KAZ_VAL_108, error values "
                    + "controlIds name them)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<PlaybookDetailResponse>> updatePlaybook(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID playbookId,
            @RequestBody @Valid PlaybookUpdateRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                PlaybookControllerLogConstant.PLAYBOOK_UPDATE_REQUEST);

        PlaybookDetailResponse response = playbookService.updatePlaybook(user, organizationId, playbookId,
                request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                PlaybookControllerLogConstant.PLAYBOOK_UPDATE_COMPLETED);

        return ResponseUtil.ok(PlaybookControllerResponseConstant.RESPONSE_PLAYBOOK_UPDATED, response);
    }

    /**
     * Purpose:
     * Soft deletes a playbook.
     *
     * Bigger picture:
     * The number and key are never reused; organization admins only.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param user           the admin who deletes it
     * @param organizationId the organization of the request
     * @param playbookId     the playbook ID
     * @return an empty 204
     */
    @DeleteMapping("/{playbookId}")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Delete playbook", description = "Soft deletes a playbook: it is no longer returned, and "
            + "its number and key are never reused; organization admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "204", description = "Deleted"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not an admin of the organization (ORG_SEC_003), "
                    + "no access to Kazan (APP_SEC_001), not a member of it, or membership or "
                    + "organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "Playbook not found, deleted or of another "
                    + "organization (KAZ_NOT_033)"),
            @ApiResponse(responseCode = "409", description = "Open incident or drill tickets or alert routes use "
                    + "the playbook (KAZ_STA_042), named in errorValues ticketKeys and alertRouteSystemKeys"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<Void>> deletePlaybook(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID playbookId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                PlaybookControllerLogConstant.PLAYBOOK_DELETE_REQUEST);

        playbookService.deletePlaybook(user, organizationId, playbookId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                PlaybookControllerLogConstant.PLAYBOOK_DELETE_COMPLETED);

        return ResponseUtil.noContent();
    }
}

package com.korur.oba.apps.otak.fact.controller;

// 1. Framework-level
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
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
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.otak.fact.constant.FactConstant;
import com.korur.oba.apps.otak.fact.constant.controller.FactControllerLogConstant;
import com.korur.oba.apps.otak.fact.constant.controller.FactControllerResponseConstant;
import com.korur.oba.apps.otak.fact.dto.request.FactCreateRequest;
import com.korur.oba.apps.otak.fact.dto.request.FactQueryRequest;
import com.korur.oba.apps.otak.fact.dto.response.FactListResponse;
import com.korur.oba.apps.otak.fact.dto.response.FactVersionPublicResponse;
import com.korur.oba.apps.otak.fact.dto.response.FactVersionResponse;
import com.korur.oba.apps.otak.fact.service.FactQueryService;
import com.korur.oba.apps.otak.fact.service.FactService;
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
 * Exposes the facts of an organization over REST. Any member with Otak access may propose one or read the valid
 * version of a key, for its own use or for public content. A member who is a person also lists the facts with every
 * version. Only an admin or owner approves or retires a version.
 *
 * Bigger picture:
 * The way into the fact domain. Role and app access are checked before a handler runs, and the service does the work.
 * A proposal only waits until a person decides on it: an agent never does, whatever its role. An agent does read the
 * valid version of a key, so that it states only what a person approved. It never gets the list, whatever its role,
 * because the list also holds texts that nobody approved or that no longer hold. The read for public content needs the
 * same access as the other read of a key: public describes the content, not the caller.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-30
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/otak/facts")
@Tag(name = "Otak | Fact Management", description = "Facts of an organization and their versions")
public class FactController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(FactController.class);

    private final FactService factService;
    private final FactQueryService factQueryService;
    private final LoggingService loggingService;

    @PostMapping
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Propose fact", description = "Proposes a version of a fact, new or existing")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Resource created successfully"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "No access (APP_SEC_001, ORG_SEC_001, 003 or 005)"),
            @ApiResponse(responseCode = "409", description = "The fact already has a proposed version (OTK_STA_016)"),
            @ApiResponse(responseCode = "422", description = "End date past (OTK_VAL_021), owner not an active person "
                    + "(OTK_VAL_022) or without Otak access (APP_VAL_002), or invalid body (GEN_VAL_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<FactVersionResponse>> proposeFact(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @RequestBody @Valid FactCreateRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, FactControllerLogConstant.FACT_PROPOSE_REQUEST);

        FactVersionResponse response = factService.propose(organizationId, user, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, FactControllerLogConstant.FACT_PROPOSE_COMPLETED);
        return ResponseUtil.created(FactControllerResponseConstant.RESPONSE_FACT_PROPOSED, response);
    }

    @PostMapping("/versions/{versionId}/approve")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Approve fact version",
            description = "Approves a proposed version and retires the approved version before it")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Malformed version id, or missing or malformed "
                    + "X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "No access (APP_SEC_001, ORG_SEC_001, 003 or 005), or "
                    + "the caller is an agent (AGT_SEC_002)"),
            @ApiResponse(responseCode = "404", description = "Version not found or of another organization "
                    + "(OTK_NOT_014)"),
            @ApiResponse(responseCode = "409", description = "The version is not proposed (OTK_STA_017)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<FactVersionResponse>> approveFactVersion(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID versionId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, FactControllerLogConstant.FACT_VERSION_APPROVE_REQUEST);

        FactVersionResponse response = factService.approve(organizationId, user, versionId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                FactControllerLogConstant.FACT_VERSION_APPROVE_COMPLETED);
        return ResponseUtil.ok(FactControllerResponseConstant.RESPONSE_FACT_VERSION_APPROVED, response);
    }

    @PostMapping("/versions/{versionId}/retire")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Retire fact version",
            description = "Retires an approved version, or declines a proposed one")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Malformed version id, or missing or malformed "
                    + "X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "No access (APP_SEC_001, ORG_SEC_001, 003 or 005), or "
                    + "the caller is an agent (AGT_SEC_002)"),
            @ApiResponse(responseCode = "404", description = "Version not found or of another organization "
                    + "(OTK_NOT_014)"),
            @ApiResponse(responseCode = "409", description = "The version is already retired (OTK_STA_018)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<FactVersionResponse>> retireFactVersion(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID versionId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, FactControllerLogConstant.FACT_VERSION_RETIRE_REQUEST);

        FactVersionResponse response = factService.retire(organizationId, user, versionId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                FactControllerLogConstant.FACT_VERSION_RETIRE_COMPLETED);
        return ResponseUtil.ok(FactControllerResponseConstant.RESPONSE_FACT_VERSION_RETIRED, response);
    }

    @GetMapping
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "List facts",
            description = "One page of the organization's facts that match the filters, by key, each with all its "
                    + "versions in every status, highest version number first. The list also holds texts that nobody "
                    + "approved: only the read of a single key gives a text to state as true. The page and its "
                    + "totals count facts, not versions. The order is fixed: sortBy and a valid sortDirection are "
                    + "ignored. An approved version whose endDate is past has ended")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "No access (APP_SEC_001, ORG_SEC_001, 003 or 005), or "
                    + "the caller is an agent (AGT_SEC_002)"),
            @ApiResponse(responseCode = "422", description = "Page below 1, amount outside 1 to 50, invalid "
                    + "sortDirection, unknown status, endsWithinDays outside 0 to 365, or a value that is no number "
                    + "or boolean (GEN_VAL_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<List<FactListResponse>>> listFacts(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Valid @ModelAttribute @ParameterObject FactQueryRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, FactControllerLogConstant.FACT_LIST_REQUEST);

        Page<FactListResponse> response = factQueryService.list(organizationId, user, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, FactControllerLogConstant.FACT_LIST_COMPLETED);
        return ResponseUtil.ok(FactControllerResponseConstant.RESPONSE_FACT_LIST_RETRIEVED, response);
    }

    @GetMapping("/{key}")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Get valid fact",
            description = "Returns the approved version of a key that has not ended, public or internal")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "No access (APP_SEC_001, ORG_SEC_001, 003 or 005)"),
            @ApiResponse(responseCode = "404", description = "Key unknown or of another organization (OTK_NOT_015), or "
                    + "no valid version (OTK_NOT_016)"),
            @ApiResponse(responseCode = "422", description = "Malformed or too long key (GEN_VAL_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<FactVersionResponse>> getValidFact(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable
            @Size(max = FactConstant.KEY_MAX_LENGTH, message = FactConstant.KEY_SIZE_MESSAGE)
            @Pattern(regexp = FactConstant.KEY_PATTERN, message = FactConstant.KEY_PATTERN_MESSAGE)
            String key) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, FactControllerLogConstant.VALID_FACT_GET_REQUEST);

        FactVersionResponse response = factQueryService.getValid(organizationId, key);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, FactControllerLogConstant.VALID_FACT_GET_COMPLETED);
        return ResponseUtil.ok(FactControllerResponseConstant.RESPONSE_VALID_FACT_RETRIEVED, response);
    }

    @GetMapping("/{key}/public")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Get valid public fact",
            description = "Returns the approved version of a key that has not ended, only when it is public, "
                    + "and without its source. Only text is meant for publication")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "No access (APP_SEC_001, ORG_SEC_001, 003 or 005)"),
            @ApiResponse(responseCode = "404", description = "Key unknown or of another organization (OTK_NOT_015), or "
                    + "no valid public version (OTK_NOT_016)"),
            @ApiResponse(responseCode = "422", description = "Malformed or too long key (GEN_VAL_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<FactVersionPublicResponse>> getValidPublicFact(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable
            @Size(max = FactConstant.KEY_MAX_LENGTH, message = FactConstant.KEY_SIZE_MESSAGE)
            @Pattern(regexp = FactConstant.KEY_PATTERN, message = FactConstant.KEY_PATTERN_MESSAGE)
            String key) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                FactControllerLogConstant.VALID_PUBLIC_FACT_GET_REQUEST);

        FactVersionPublicResponse response = factQueryService.getValidPublic(organizationId, key);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                FactControllerLogConstant.VALID_PUBLIC_FACT_GET_COMPLETED);
        return ResponseUtil.ok(FactControllerResponseConstant.RESPONSE_VALID_PUBLIC_FACT_RETRIEVED, response);
    }
}

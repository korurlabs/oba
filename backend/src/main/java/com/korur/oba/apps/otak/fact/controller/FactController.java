package com.korur.oba.apps.otak.fact.controller;

// 1. Framework-level
import org.springframework.http.ResponseEntity;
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
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.otak.fact.constant.controller.FactControllerLogConstant;
import com.korur.oba.apps.otak.fact.constant.controller.FactControllerResponseConstant;
import com.korur.oba.apps.otak.fact.dto.request.FactCreateRequest;
import com.korur.oba.apps.otak.fact.dto.response.FactVersionResponse;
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
 * REST controller for the facts of an organization. Any member with Otak access may propose one.
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-27
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/otak/facts")
@Tag(name = "Otak | Fact Management", description = "Facts of an organization and their versions")
public class FactController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(FactController.class);

    private final FactService factService;
    private final LoggingService loggingService;

    @PostMapping
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Propose fact", description = "Proposes a version of the fact with this key, and creates the "
            + "fact when the key is new. The version waits for a decision; an approved version stays as it is.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Resource created successfully"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "No Otak access (APP_SEC_001), GUEST role (ORG_SEC_003), "
                    + "or no active membership or organization (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "409", description = "The fact already has a proposed version (OTK_STA_016)"),
            @ApiResponse(responseCode = "422", description = "End date before today in UTC (OTK_VAL_021), owner no "
                    + "active person of the organization (OTK_VAL_022) or without Otak access (APP_VAL_002), or "
                    + "invalid request body (GEN_VAL_001)"),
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
}

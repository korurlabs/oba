package com.korur.oba.apps.skills.release.controller;

// 1. Framework-level
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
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
import com.korur.oba.apps.skills.release.constant.controller.ReleaseControllerLogConstant;
import com.korur.oba.apps.skills.release.constant.controller.ReleaseControllerResponseConstant;
import com.korur.oba.apps.skills.release.dto.request.PackParentRequest;
import com.korur.oba.apps.skills.release.dto.response.PackParentResponse;
import com.korur.oba.apps.skills.release.service.RepositoryPackService;

/**
 * Moves a pack of the organization named by the X-Organization-ID header under another parent, or to
 * the root, through {@link RepositoryPackService}, which releases every repository whose composition
 * the move changes. It sits beside the pack order endpoints because it re-releases repositories, which
 * the pack domain cannot do without depending on releases. Only an OWNER may call it.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/skills/packs/{id}/parent")
@Tag(name = "Repository packs", description = "The packs a repository composes, in position order")
public class PackParentController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(PackParentController.class);

    private final RepositoryPackService repositoryPackService;
    private final LoggingService loggingService;

    /**
     * Moves a pack under another parent, or to the root.
     */
    @PutMapping
    @RequiredUserAccess(OrganizationMemberRole.OWNER)
    @Operation(summary = "Move a pack under another parent",
            description = "The pack and every pack below it take the new parent's chain. Refused when the parent is "
                    + "missing or deleted, when it is the pack itself or a pack below it, and when an override in the "
                    + "pack or a pack below it has no matching item in the new chain or replaces an item the new chain "
                    + "locks. Every repository that composes the pack or a pack below it and whose composition changes "
                    + "is validated the way a pack list change is, then released, in one transaction. The same parent "
                    + "as now creates no release")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "X-Organization-ID missing or not a UUID, id not a UUID, or the body malformed"),
            @ApiResponse(responseCode = "401", description = "No valid JWT"),
            @ApiResponse(responseCode = "403", description = "Not an OWNER of the organization"),
            @ApiResponse(responseCode = "404", description = "SKL_NF_001: no such pack or parent in the organization, or "
                    + "it is deleted; errorValues.packId names the one not found"),
            @ApiResponse(responseCode = "409", description = "SKL_CFG_037: the parent is the pack itself or a pack below "
                    + "it; SKL_CFG_003: a changed composition gets one path from two packs not on one chain, "
                    + "errorValues.violations lists them"),
            @ApiResponse(responseCode = "422", description = "SKL_CFG_031: an item of the pack or a pack below it is "
                    + "locked by the new chain; SKL_CFG_001: an override has no matching item in the new chain "
                    + "(OVERRIDE_BASE_MISSING) or a changed composition breaks a rule, such as HOOK_SCRIPT_MISSING; "
                    + "errorValues.violations lists every violation"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<PackParentResponse>> setParent(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID id,
            @Valid @RequestBody PackParentRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ReleaseControllerLogConstant.PACK_PARENT_REQUEST,
                id, organizationId, request.parentPackId());
        PackParentResponse response = repositoryPackService.setPackParent(user, organizationId, id, request);
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ReleaseControllerLogConstant.PACK_PARENT_COMPLETED,
                id, organizationId, response.parentPackId(), response.releaseCount());
        return ResponseUtil.ok(ReleaseControllerResponseConstant.RESPONSE_PACK_PARENT_SET, response);
    }
}

package com.korur.oba.apps.skills.repository.controller;

// 1. Framework-level
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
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
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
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
import com.korur.oba.apps.skills.release.dto.response.RepositoryCreateResponse;
import com.korur.oba.apps.skills.release.service.RepositoryPackService;
import com.korur.oba.apps.skills.repository.constant.controller.RepositoryControllerLogConstant;
import com.korur.oba.apps.skills.repository.constant.controller.RepositoryControllerResponseConstant;
import com.korur.oba.apps.skills.repository.dto.request.RepositoryCreateRequest;
import com.korur.oba.apps.skills.repository.dto.request.RepositoryUpdateRequest;
import com.korur.oba.apps.skills.repository.dto.response.RepositoryResponse;
import com.korur.oba.apps.skills.repository.service.RepositoryQueryService;
import com.korur.oba.apps.skills.repository.service.RepositoryService;

/**
 * Repositories of the organization named by the X-Organization-ID header. An OWNER connects one
 * by its git remote through {@link RepositoryPackService}, which builds its first release in the
 * same transaction; ingest also connects one when a recorder first reports it. This controller
 * lists them and changes their name, ticket URL template and status.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/skills/repositories")
@Tag(name = "Repositories", description = "Repositories of the organization and their settings")
public class RepositoryController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(RepositoryController.class);

    private final RepositoryService repositoryService;
    private final RepositoryQueryService repositoryQueryService;
    private final RepositoryPackService repositoryPackService;
    private final LoggingService loggingService;

    /**
     * Lists every repository of the organization.
     */
    @GetMapping
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "List the repositories of the organization",
            description = "Every repository, ARCHIVED ones included, ordered by name")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "X-Organization-ID missing or not a UUID"),
            @ApiResponse(responseCode = "401", description = "No valid JWT"),
            @ApiResponse(responseCode = "403", description = "Not a member with access to the organization"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<List<RepositoryResponse>>> getRepositories(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                RepositoryControllerLogConstant.REPOSITORY_LIST_REQUEST, organizationId);

        List<RepositoryResponse> response = repositoryQueryService.getRepositories(organizationId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                RepositoryControllerLogConstant.REPOSITORY_LIST_COMPLETED, response.size(), organizationId);

        return ResponseUtil.ok(RepositoryControllerResponseConstant.RESPONSE_REPOSITORIES_RETRIEVED, response);
    }

    /**
     * Purpose:
     * Reads one repository of the organization, in the shape {@link #getRepositories} lists it.
     *
     * Bigger picture:
     * Serves the repository page to every member who may read the list. An ARCHIVED repository is answered too, as
     * the list shows it, and a repository of another organization answers SKL_NF_001 like an unknown id, so its
     * existence is not revealed.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @GetMapping("/{id}")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Read a repository of the organization",
            description = "The repository as the list gives it; an ARCHIVED repository is answered too")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "X-Organization-ID missing or not a UUID, or id not a UUID"),
            @ApiResponse(responseCode = "401", description = "No valid JWT"),
            @ApiResponse(responseCode = "403", description = "Not a member with access to the organization"),
            @ApiResponse(responseCode = "404", description = "SKL_NF_001: the organization has no repository of that id"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<RepositoryResponse>> getRepository(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID id) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                RepositoryControllerLogConstant.REPOSITORY_GET_REQUEST, id, organizationId);

        RepositoryResponse response = repositoryQueryService.getRepository(organizationId, id);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                RepositoryControllerLogConstant.REPOSITORY_GET_COMPLETED, id, organizationId);

        return ResponseUtil.ok(RepositoryControllerResponseConstant.RESPONSE_REPOSITORY_RETRIEVED, response);
    }

    /**
     * Connects a repository by its git remote and builds its first release from the organization's
     * required packs plus the packs the owner chose.
     */
    @PostMapping
    @RequiredUserAccess(OrganizationMemberRole.OWNER)
    @Operation(summary = "Connect a repository by its git remote",
            description = "Adds the repository ACTIVE with the chosen packs as its own pack list and, in the same "
                    + "transaction, builds its first release from the organization's required packs plus the chosen "
                    + "ones; packs left out or empty compose the required packs only. A refusal connects nothing. "
                    + "The next oba skills sync in a checkout delivers the release. A name left out or null takes the "
                    + "last part of the remote")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Repository connected with its first release"),
            @ApiResponse(responseCode = "400", description = "X-Organization-ID missing or not a UUID, or malformed body; "
                    + "GEN_API_001 with remoteUrl: the remote is not an accepted git remote"),
            @ApiResponse(responseCode = "401", description = "No valid JWT"),
            @ApiResponse(responseCode = "403", description = "GEN_SEC_003: the caller is not OWNER"),
            @ApiResponse(responseCode = "404", description = "SKL_NF_001 with packId: a chosen pack is not one of the "
                    + "organization's packs, or is deleted"),
            @ApiResponse(responseCode = "409", description = "SKL_VAL_019 with repositoryId and status: the organization "
                    + "already has a repository with this remote, ACTIVE or ARCHIVED; SKL_CFG_038: no composed pack "
                    + "(required or chosen) nor an ancestor of one has an approved version, so the repository would get "
                    + "no release; SKL_CFG_003 with violations: the composition gives a path from two packs not on one chain"),
            @ApiResponse(responseCode = "422", description = "GEN_VAL_001: a field is invalid, such as more than 50 "
                    + "packs; SKL_CFG_001 with violations: a chosen pack is listed twice (PACK_DUPLICATE) or the "
                    + "composition breaks a rule; SKL_CFG_026 with rootPath: a chosen folder is malformed, reserved, "
                    + "taken or overlaps another"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<RepositoryCreateResponse>> createRepository(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Valid @RequestBody RepositoryCreateRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                RepositoryControllerLogConstant.REPOSITORY_CREATE_REQUEST, organizationId);

        RepositoryCreateResponse response = repositoryPackService.createRepository(user, organizationId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, RepositoryControllerLogConstant.REPOSITORY_CREATE_COMPLETED,
                response.repository().id(), organizationId, response.release().number());

        return ResponseUtil.created(RepositoryControllerResponseConstant.RESPONSE_REPOSITORY_CREATED, response);
    }

    /**
     * Changes the name, ticket URL template or status of a repository.
     */
    @PatchMapping("/{id}")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Change the name, ticket URL template or status of a repository",
            description = "A field left out or null keeps its value; an empty ticketUrlTemplate removes it. "
                    + "Ingest for an ARCHIVED repository answers 422 SKL_VAL_002")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Repository updated"),
            @ApiResponse(responseCode = "400", description = "X-Organization-ID missing or not a UUID, or malformed body"),
            @ApiResponse(responseCode = "401", description = "No valid JWT"),
            @ApiResponse(responseCode = "403", description = "GEN_SEC_003: the caller is not ADMIN"),
            @ApiResponse(responseCode = "404", description = "SKL_NF_001: no such repository in the organization"),
            @ApiResponse(responseCode = "422", description = "GEN_VAL_001: a field is invalid"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<RepositoryResponse>> updateRepository(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID id,
            @Valid @RequestBody RepositoryUpdateRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                RepositoryControllerLogConstant.REPOSITORY_UPDATE_REQUEST, id, organizationId);

        RepositoryResponse response = repositoryService.updateRepository(user, organizationId, id, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                RepositoryControllerLogConstant.REPOSITORY_UPDATE_COMPLETED, id, organizationId);

        return ResponseUtil.ok(RepositoryControllerResponseConstant.RESPONSE_REPOSITORY_UPDATED, response);
    }
}

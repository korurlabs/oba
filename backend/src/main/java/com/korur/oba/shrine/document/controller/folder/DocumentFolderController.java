package com.korur.oba.shrine.document.controller.folder;

// 1. Framework-level
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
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
import com.korur.oba.shrine.document.constant.controller.folder.DocumentFolderControllerLogConstant;
import com.korur.oba.shrine.document.constant.controller.folder.DocumentFolderControllerResponseConstant;
import com.korur.oba.shrine.document.dto.response.folder.DocumentFolderResponse;
import com.korur.oba.shrine.document.service.folder.DocumentFolderQueryService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * Purpose:
 * Serves the folders of an organization's document library under /document-folders, beside /documents.
 *
 * Bigger picture:
 * Members of the header organization with Otak access reach it, and each method delegates to the query service.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-11
 * @updated 2026-12-11
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/document-folders")
@Tag(name = "Document Folders", description = "Folders of an organization's document library")
public class DocumentFolderController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DocumentFolderController.class);

    private final DocumentFolderQueryService documentFolderQueryService;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Lists every folder of the organization flat, by name with case ignored.
     *
     * Bigger picture:
     * One call gives the client the whole library to build the tree from parentId.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param user          the authenticated user, resolved by {@link GetUser}
     * @param organizationId the organization from the X-Organization-ID header
     * @return 200 with every {@link DocumentFolderResponse} of the organization
     */
    @GetMapping
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "List document folders",
            description = "Every folder of the organization, flat and unpaged, by name with case ignored, each with "
                    + "its parent, its direct document count and its last editor.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "401", description = "No valid JWT"),
            @ApiResponse(responseCode = "403", description = "GUEST role, not a member of the organization, or no "
                    + "access to Otak"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<List<DocumentFolderResponse>>> listDocumentFolders(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, DocumentFolderControllerLogConstant.FOLDER_LIST_REQUEST);

        List<DocumentFolderResponse> response = documentFolderQueryService.list(user, organizationId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                DocumentFolderControllerLogConstant.FOLDER_LIST_COMPLETED, response.size());

        return ResponseUtil.ok(DocumentFolderControllerResponseConstant.RESPONSE_FOLDER_LIST_RETRIEVED, response);
    }
}

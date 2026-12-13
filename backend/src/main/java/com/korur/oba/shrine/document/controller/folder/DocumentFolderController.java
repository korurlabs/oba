package com.korur.oba.shrine.document.controller.folder;

// 1. Framework-level
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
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
import com.korur.oba.shrine.document.constant.controller.folder.DocumentFolderControllerLogConstant;
import com.korur.oba.shrine.document.constant.controller.folder.DocumentFolderControllerResponseConstant;
import com.korur.oba.shrine.document.dto.request.folder.DocumentFolderCreateRequest;
import com.korur.oba.shrine.document.dto.request.folder.DocumentFolderMoveRequest;
import com.korur.oba.shrine.document.dto.request.folder.DocumentFolderRenameRequest;
import com.korur.oba.shrine.document.dto.response.folder.DocumentFolderResponse;
import com.korur.oba.shrine.document.service.folder.DocumentFolderQueryService;
import com.korur.oba.shrine.document.service.folder.DocumentFolderService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * Purpose:
 * Serves the folders of an organization's document library under /document-folders, beside /documents.
 *
 * Bigger picture:
 * Members of the header organization with Otak access reach it, and each method delegates to the query or write service.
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
    private final DocumentFolderService documentFolderService;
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

    /**
     * Purpose:
     * Creates a folder at the root of the library or under the given parent.
     *
     * Bigger picture:
     * The body is validated here, and the service checks access, the parent and the sibling name.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param user           the authenticated user, resolved by {@link GetUser}
     * @param organizationId the organization from the X-Organization-ID header
     * @param request        the name and the optional parent
     * @return 201 with the new {@link DocumentFolderResponse}
     */
    @PostMapping
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Create document folder",
            description = "Creates a folder at the root of the library, or under parentId. The name is trimmed, "
                    + "1 to 100 characters, without a slash or backslash, and unique among its siblings with "
                    + "case ignored.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Resource created successfully"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "401", description = "No valid JWT"),
            @ApiResponse(responseCode = "403", description = "GUEST role, not a member of the organization, or no "
                    + "access to Otak"),
            @ApiResponse(responseCode = "404", description = "Parent folder not found or of another organization "
                    + "(DOC_NOT_003)"),
            @ApiResponse(responseCode = "409", description = "A sibling has this name, case ignored (DOC_STA_003)"),
            @ApiResponse(responseCode = "422", description = "Invalid request body (GEN_VAL_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<DocumentFolderResponse>> createDocumentFolder(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @RequestBody @Valid DocumentFolderCreateRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, DocumentFolderControllerLogConstant.FOLDER_CREATE_REQUEST,
                request.parentId());

        DocumentFolderResponse response = documentFolderService.create(organizationId, user, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                DocumentFolderControllerLogConstant.FOLDER_CREATE_COMPLETED, response.id());

        return ResponseUtil.created(DocumentFolderControllerResponseConstant.RESPONSE_FOLDER_CREATED, response);
    }

    /**
     * Purpose:
     * Renames a folder in place; its parent and documents stay.
     *
     * Bigger picture:
     * The body is validated here, and the service checks access, the folder and the sibling name.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param user           the authenticated user, resolved by {@link GetUser}
     * @param organizationId the organization from the X-Organization-ID header
     * @param folderId       the folder to rename
     * @param request        the new name
     * @return 200 with the renamed {@link DocumentFolderResponse}
     */
    @PutMapping("/{folderId}")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Rename document folder",
            description = "Renames a folder in place. The name is trimmed, 1 to 100 characters, without a slash or "
                    + "backslash, and unique among its siblings with case ignored; the folder may keep its name or "
                    + "change only its case.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "401", description = "No valid JWT"),
            @ApiResponse(responseCode = "403", description = "GUEST role, not a member of the organization, or no "
                    + "access to Otak"),
            @ApiResponse(responseCode = "404", description = "Folder not found or of another organization "
                    + "(DOC_NOT_003)"),
            @ApiResponse(responseCode = "409", description = "Another sibling has this name, case ignored "
                    + "(DOC_STA_003)"),
            @ApiResponse(responseCode = "422", description = "Invalid request body (GEN_VAL_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<DocumentFolderResponse>> renameDocumentFolder(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID folderId,
            @RequestBody @Valid DocumentFolderRenameRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, DocumentFolderControllerLogConstant.FOLDER_RENAME_REQUEST,
                folderId);

        DocumentFolderResponse response = documentFolderService.rename(organizationId, user, folderId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                DocumentFolderControllerLogConstant.FOLDER_RENAME_COMPLETED, folderId);

        return ResponseUtil.ok(DocumentFolderControllerResponseConstant.RESPONSE_FOLDER_RENAMED, response);
    }

    /**
     * Purpose:
     * Moves a folder, with its subfolders and documents, under another folder or to the root.
     *
     * Bigger picture:
     * The body is validated here, and the service checks access, both folders, the subtree and the name.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param user           the authenticated user, resolved by {@link GetUser}
     * @param organizationId the organization from the X-Organization-ID header
     * @param folderId       the folder to move
     * @param request        the new parent, null for the root
     * @return 200 with the moved {@link DocumentFolderResponse}
     */
    @PatchMapping("/{folderId}/parent")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Move document folder",
            description = "Moves a folder with its subfolders and documents under parentId, or to the root of the "
                    + "library when parentId is empty. The new parent can not be the folder itself or one of its "
                    + "own subfolders, and no folder under it may have the same name, case ignored.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "401", description = "No valid JWT"),
            @ApiResponse(responseCode = "403", description = "GUEST role, not a member of the organization, or no "
                    + "access to Otak"),
            @ApiResponse(responseCode = "404", description = "Folder or parent folder not found or of another "
                    + "organization (DOC_NOT_003)"),
            @ApiResponse(responseCode = "409", description = "A folder under the new parent has this name, case "
                    + "ignored (DOC_STA_003)"),
            @ApiResponse(responseCode = "422", description = "The new parent is the folder itself or one of its own "
                    + "subfolders (DOC_VAL_006), or an invalid request body (GEN_VAL_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<DocumentFolderResponse>> moveDocumentFolder(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID folderId,
            @RequestBody @Valid DocumentFolderMoveRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, DocumentFolderControllerLogConstant.FOLDER_MOVE_REQUEST,
                folderId, request.parentId());

        DocumentFolderResponse response = documentFolderService.move(organizationId, user, folderId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                DocumentFolderControllerLogConstant.FOLDER_MOVE_COMPLETED, folderId);

        return ResponseUtil.ok(DocumentFolderControllerResponseConstant.RESPONSE_FOLDER_MOVED, response);
    }

    /**
     * Purpose:
     * Deletes an empty folder for good.
     *
     * Bigger picture:
     * The service checks access, the folder and that no subfolder or document is left in it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param user           the authenticated user, resolved by {@link GetUser}
     * @param organizationId the organization from the X-Organization-ID header
     * @param folderId       the folder to delete
     * @return an empty 204
     */
    @DeleteMapping("/{folderId}")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Delete document folder",
            description = "Deletes a folder for good. Only an empty folder is deleted: one that holds subfolders or "
                    + "documents is refused.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "204", description = "Deleted"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "401", description = "No valid JWT"),
            @ApiResponse(responseCode = "403", description = "GUEST role, not a member of the organization, or no "
                    + "access to Otak"),
            @ApiResponse(responseCode = "404", description = "Folder not found or of another organization "
                    + "(DOC_NOT_003)"),
            @ApiResponse(responseCode = "409", description = "The folder holds subfolders or documents (DOC_STA_004)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<Void>> deleteDocumentFolder(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID folderId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, DocumentFolderControllerLogConstant.FOLDER_DELETE_REQUEST,
                folderId);

        documentFolderService.delete(organizationId, user, folderId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                DocumentFolderControllerLogConstant.FOLDER_DELETE_COMPLETED, folderId);

        return ResponseUtil.noContent();
    }
}

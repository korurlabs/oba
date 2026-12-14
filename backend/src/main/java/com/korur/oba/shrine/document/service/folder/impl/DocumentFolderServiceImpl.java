package com.korur.oba.shrine.document.service.folder.impl;

// 1. Framework-level
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.ResourceAccessAction;
import com.korur.oba.shrine.access.enums.ResourceAccessType;
import com.korur.oba.shrine.document.constant.service.folder.DocumentFolderServiceLogConstant;
import com.korur.oba.shrine.document.dto.request.folder.DocumentFolderCreateRequest;
import com.korur.oba.shrine.document.dto.request.folder.DocumentFolderMoveRequest;
import com.korur.oba.shrine.document.dto.request.folder.DocumentFolderRenameRequest;
import com.korur.oba.shrine.document.dto.response.folder.DocumentFolderResponse;
import com.korur.oba.shrine.document.entity.folder.DocumentFolder;
import com.korur.oba.shrine.document.mapper.folder.DocumentFolderMapper;
import com.korur.oba.shrine.document.repository.folder.DocumentFolderRepository;
import com.korur.oba.shrine.document.service.document.DocumentQueryService;
import com.korur.oba.shrine.document.service.folder.DocumentFolderService;
import com.korur.oba.shrine.document.validator.folder.DocumentFolderValidator;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.service.OrganizationAccessService;

/**
 * Purpose:
 * Implements the writes of document folders defined by {@link DocumentFolderService}.
 *
 * Bigger picture:
 * Checks Otak access, validates the parent and the name through the folder validator, saves
 * through the repository and hands the result to the folder mapper.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-11
 * @updated 2026-12-11
 */
@Service
@RequiredArgsConstructor
public class DocumentFolderServiceImpl implements DocumentFolderService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DocumentFolderServiceImpl.class);

    private final DocumentFolderRepository documentFolderRepository;
    private final DocumentFolderValidator documentFolderValidator;
    private final DocumentFolderMapper documentFolderMapper;
    private final DocumentQueryService documentQueryService;
    private final OrganizationAccessService organizationAccessService;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Creates the folder after the access, parent and name checks, and returns it with no documents.
     *
     * Bigger picture:
     * Runs in one read-write transaction, so the checks and the save see the same state.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param organizationId the organization from the checked request header
     * @param user           the caller
     * @param request        the name and the optional parent
     * @return the new folder, with no documents
     */
    @Override
    @Transactional
    public DocumentFolderResponse create(UUID organizationId, User user, DocumentFolderCreateRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DocumentFolderServiceLogConstant.CREATING_FOLDER,
                request.parentId());

        // Folders follow Otak access: the role and app that writing a relation needs
        verifyWriteAccess(organizationId, user);

        // The parent, when given, is a folder of the organization
        ensureParentExists(organizationId, request.parentId());

        // The name is stored trimmed and no sibling may have it, case ignored
        String name = request.name().trim();
        documentFolderValidator.ensureNameFree(organizationId, request.parentId(), name, null);

        // The new folder, with the caller as creator and last editor
        DocumentFolder folder = DocumentFolder.builder()
                .organizationId(organizationId)
                .parentId(request.parentId())
                .name(name)
                .createdById(user.getId())
                .updatedById(user.getId())
                .build();
        folder = saveFolder(folder);

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DocumentFolderServiceLogConstant.FOLDER_CREATED,
                folder.getId(), folder.getParentId());

        // A new folder holds no documents yet
        return documentFolderMapper.toResponse(folder, 0L);
    }

    /**
     * Purpose:
     * Renames the folder after the access and name checks, keeping its place and documents.
     *
     * Bigger picture:
     * Runs in one read-write transaction, so the checks and the save see the same state.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param organizationId the organization from the checked request header
     * @param user           the caller
     * @param folderId       the folder to rename
     * @param request        the new name
     * @return the renamed folder, with its direct document count
     */
    @Override
    @Transactional
    public DocumentFolderResponse rename(UUID organizationId, User user, UUID folderId,
                                         DocumentFolderRenameRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DocumentFolderServiceLogConstant.RENAMING_FOLDER,
                folderId);

        // Folders follow Otak access: the role and app that writing a relation needs
        verifyWriteAccess(organizationId, user);

        // The folder, only when it belongs to the organization
        DocumentFolder folder = documentFolderValidator.ensureFolderExists(organizationId, folderId);

        // The name is stored trimmed and no other sibling may have it, case ignored
        String name = request.name().trim();
        documentFolderValidator.ensureNameFree(organizationId, folder.getParentId(), name, folderId);

        // The new name, with the caller as last editor
        folder.setName(name);
        folder.setUpdatedById(user.getId());
        folder = saveFolder(folder);

        // The documents filed directly in it, which a rename leaves where they are
        long documentCount = documentFolderRepository.countDocumentsInFolder(organizationId, folderId);

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DocumentFolderServiceLogConstant.FOLDER_RENAMED,
                folderId);
        return documentFolderMapper.toResponse(folder, documentCount);
    }

    /**
     * Purpose:
     * Moves the folder after the access, folder, parent, subtree and name checks.
     *
     * Bigger picture:
     * Locks the folder tree of the organization first, so no concurrent move or delete can pass
     * its checks against a tree this move is about to change.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param organizationId the organization from the checked request header
     * @param user           the caller
     * @param folderId       the folder to move
     * @param request        the new parent, null for the root
     * @return the moved folder, with its direct document count
     */
    @Override
    @Transactional
    public DocumentFolderResponse move(UUID organizationId, User user, UUID folderId,
                                       DocumentFolderMoveRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DocumentFolderServiceLogConstant.MOVING_FOLDER,
                folderId, request.parentId());

        // Folders follow Otak access: the role and app that writing a relation needs
        verifyWriteAccess(organizationId, user);

        // The whole folder tree of the organization, locked so no other move or delete changes it meanwhile
        List<DocumentFolder> folders = documentFolderRepository.findAllOfOrganizationForUpdate(organizationId);

        // The folder and its new parent, when given, only when they belong to the organization
        DocumentFolder folder = documentFolderValidator.ensureFolderExists(organizationId, folderId);
        ensureParentExists(organizationId, request.parentId());

        // The new parent is outside the folder's own subtree and has no folder with its name
        documentFolderValidator.ensureFitsUnder(organizationId, folder, request.parentId(), folders);

        // The new parent, with the caller as last editor; subfolders and documents move with it
        folder.setParentId(request.parentId());
        folder.setUpdatedById(user.getId());
        folder = saveFolder(folder);

        // The documents filed directly in it, which a move leaves in the folder
        long documentCount = documentFolderRepository.countDocumentsInFolder(organizationId, folderId);

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DocumentFolderServiceLogConstant.FOLDER_MOVED,
                folderId, request.parentId());
        return documentFolderMapper.toResponse(folder, documentCount);
    }

    /**
     * Purpose:
     * Deletes the folder after the access, folder and emptiness checks.
     *
     * Bigger picture:
     * Locks the folder tree of the organization first, so no concurrent move puts a folder into
     * this one between the check and the delete.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param organizationId the organization from the checked request header
     * @param user           the caller
     * @param folderId       the folder to delete
     */
    @Override
    @Transactional
    public void delete(UUID organizationId, User user, UUID folderId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DocumentFolderServiceLogConstant.DELETING_FOLDER,
                folderId);

        // Folders follow Otak access: the role and app that writing a relation needs
        verifyWriteAccess(organizationId, user);

        // The whole folder tree of the organization, locked so no move puts a folder into this one meanwhile
        documentFolderRepository.findAllOfOrganizationForUpdate(organizationId);

        // The folder, only when it belongs to the organization
        DocumentFolder folder = documentFolderValidator.ensureFolderExists(organizationId, folderId);

        // Only an empty folder is deleted: no subfolder and no document filed in it
        boolean holdsDocuments = documentQueryService.existsInFolder(organizationId, folderId);
        documentFolderValidator.ensureFolderEmpty(organizationId, folderId, holdsDocuments);

        // The folder is removed for good; the library has no recycle bin
        deleteFolder(folder);

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DocumentFolderServiceLogConstant.FOLDER_DELETED,
                folderId);
    }

    /**
     * Purpose:
     * Checks that the caller holds the role and app that writing a relation needs in Otak.
     *
     * Bigger picture:
     * Folders have no grants of their own, so they follow the access of the relations they file.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param organizationId the organization from the checked request header
     * @param user           the caller
     */
    private void verifyWriteAccess(UUID organizationId, User user) {
        ResourceAccessType ownerAccess = ResourceAccessType.RELATION;
        organizationAccessService.verifyOrganizationAccess(organizationId, user.getId(),
                ownerAccess.minimumRole(ResourceAccessAction.WRITE), ownerAccess.getApp());
    }

    /**
     * Purpose:
     * Ensures a given parent is a folder of the organization.
     *
     * Bigger picture:
     * Stops a folder from hanging under a missing folder or one of another organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param organizationId the organization of the request
     * @param parentId       the parent, or null for the root
     */
    private void ensureParentExists(UUID organizationId, UUID parentId) {
        // No parent puts the folder at the root of the library
        if (parentId == null) {
            return;
        }
        documentFolderValidator.ensureFolderExists(organizationId, parentId);
    }

    /**
     * Purpose:
     * Saves and flushes the folder, turning a sibling name index violation into 409.
     *
     * Bigger picture:
     * The flush makes a request that took the name after the check fail here, not with 500 at
     * commit, and gives the response the new last-change time.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param folder the folder to save
     * @return the saved folder
     */
    private DocumentFolder saveFolder(DocumentFolder folder) {
        try {
            return documentFolderRepository.saveAndFlush(folder);
        } catch (DataIntegrityViolationException exception) {
            documentFolderValidator.ensureNameFreeOnSave(exception, folder.getOrganizationId(), folder.getParentId());
            throw exception;
        }
    }

    /**
     * Purpose:
     * Deletes and flushes the folder, turning a foreign key violation into 409.
     *
     * Bigger picture:
     * The flush makes a document or subfolder filed in it after the emptiness check fail here,
     * not with 500 at commit.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param folder the folder to delete
     */
    private void deleteFolder(DocumentFolder folder) {
        try {
            documentFolderRepository.delete(folder);
            documentFolderRepository.flush();
        } catch (DataIntegrityViolationException exception) {
            documentFolderValidator.ensureFolderEmptyOnDelete(exception, folder.getOrganizationId(), folder.getId());
            throw exception;
        }
    }
}

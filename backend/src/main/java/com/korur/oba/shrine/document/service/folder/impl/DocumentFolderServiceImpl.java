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
 * Implements the writes of document folders. The contract is on {@link DocumentFolderService}.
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
     * {@inheritDoc}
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
     * {@inheritDoc}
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
     * {@inheritDoc}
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
     * {@inheritDoc}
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

    private void verifyWriteAccess(UUID organizationId, User user) {
        ResourceAccessType ownerAccess = ResourceAccessType.RELATION;
        organizationAccessService.verifyOrganizationAccess(organizationId, user.getId(),
                ownerAccess.minimumRole(ResourceAccessAction.WRITE), ownerAccess.getApp());
    }

    private void ensureParentExists(UUID organizationId, UUID parentId) {
        // No parent puts the folder at the root of the library
        if (parentId == null) {
            return;
        }
        documentFolderValidator.ensureFolderExists(organizationId, parentId);
    }

    /**
     * Saves and flushes the folder, so a request that took the same name after the check hits the
     * unique index now and the caller gets 409 instead of 500 at commit, and the response carries
     * the new last-change time.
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
     * Deletes and flushes the folder, so a document or subfolder filed in it after the emptiness
     * check hits its foreign key now and the caller gets 409 instead of 500 at commit.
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

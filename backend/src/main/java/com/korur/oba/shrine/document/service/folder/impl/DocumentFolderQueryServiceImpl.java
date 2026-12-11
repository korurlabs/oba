package com.korur.oba.shrine.document.service.folder.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.ResourceAccessAction;
import com.korur.oba.shrine.access.enums.ResourceAccessType;
import com.korur.oba.shrine.document.constant.service.folder.DocumentFolderServiceLogConstant;
import com.korur.oba.shrine.document.dto.projection.folder.DocumentFolderCountProjection;
import com.korur.oba.shrine.document.dto.response.folder.DocumentFolderResponse;
import com.korur.oba.shrine.document.entity.folder.DocumentFolder;
import com.korur.oba.shrine.document.mapper.folder.DocumentFolderMapper;
import com.korur.oba.shrine.document.repository.folder.DocumentFolderRepository;
import com.korur.oba.shrine.document.service.folder.DocumentFolderQueryService;
import com.korur.oba.shrine.document.validator.folder.DocumentFolderValidator;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.service.OrganizationAccessService;

/**
 * Implements the reads of document folders. The contract is on {@link DocumentFolderQueryService}.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DocumentFolderQueryServiceImpl implements DocumentFolderQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DocumentFolderQueryServiceImpl.class);

    private final DocumentFolderRepository documentFolderRepository;
    private final DocumentFolderValidator documentFolderValidator;
    private final DocumentFolderMapper documentFolderMapper;
    private final OrganizationAccessService organizationAccessService;
    private final LoggingService loggingService;

    /**
     * {@inheritDoc}
     *
     * Folders file the documents of relations and have no grants of their own, so the check
     * is the one the document list makes without a relation filter.
     */
    @Override
    public List<DocumentFolderResponse> list(User user, UUID organizationId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DocumentFolderServiceLogConstant.LISTING_FOLDERS);

        // Folders follow Otak access: the role and app that reading a relation needs
        ResourceAccessType ownerAccess = ResourceAccessType.RELATION;
        organizationAccessService.verifyOrganizationAccess(organizationId, user.getId(),
                ownerAccess.minimumRole(ResourceAccessAction.READ), ownerAccess.getApp());

        // Every folder of the organization, by name
        List<DocumentFolder> folders = documentFolderRepository.findAllOfOrganization(organizationId);

        // The documents filed directly in each folder, counted in one query for the whole library
        Map<UUID, Long> documentCounts = countDocumentsPerFolder(organizationId);

        // The responses, with the last editor of every folder read in one batch
        List<DocumentFolderResponse> responses = documentFolderMapper.toListResponses(folders, documentCounts);

        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DocumentFolderServiceLogConstant.FOLDERS_LISTED,
                responses.size());
        return responses;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public DocumentFolder getEntity(UUID organizationId, UUID folderId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DocumentFolderServiceLogConstant.READING_FOLDER,
                folderId);

        // The folder, only when it belongs to the organization
        DocumentFolder folder = documentFolderValidator.ensureFolderExists(organizationId, folderId);

        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DocumentFolderServiceLogConstant.FOLDER_READ, folderId);
        return folder;
    }

    private Map<UUID, Long> countDocumentsPerFolder(UUID organizationId) {
        Map<UUID, Long> documentCounts = new HashMap<>();
        for (DocumentFolderCountProjection row : documentFolderRepository.countDocumentsPerFolder(organizationId)) {
            documentCounts.put(row.getFolderId(), row.getDocumentCount());
        }
        return documentCounts;
    }
}

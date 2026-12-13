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
 * Purpose:
 * Implements the reads of document folders defined by {@link DocumentFolderQueryService}.
 *
 * Bigger picture:
 * Checks Otak access, reads the folders and their document counts through the repository and
 * hands them to the folder mapper. The class-wide read-only transaction keeps the folders, the
 * counts and the editor lookup of the mapper on one consistent state.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-11
 * @updated 2026-12-11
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
     * Purpose:
     * Lists every folder of the organization with its direct document count and last editor,
     * after checking that the caller may read relations in Otak.
     *
     * Bigger picture:
     * Folders file the documents of relations and have no grants of their own, so the check is
     * the one the document list makes without a relation filter. The counts come from one grouped
     * query for the whole library, never one query per folder.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param user           the caller
     * @param organizationId the organization from the checked request header
     * @return the folders, each with its direct document count and last editor
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException without the role or Otak access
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
     * Purpose:
     * Reads one folder entity of the organization through the folder validator.
     *
     * Bigger picture:
     * The validator holds the single lookup of one folder by id, so a folder of another
     * organization answers not found here as everywhere else in the document domain.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param organizationId the organization
     * @param folderId       the folder
     * @return the entity
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException DOC_NOT_003, also for a
     *         folder of another organization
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

    /**
     * Purpose:
     * Turns the grouped document count rows of the organization into a map from folder id to
     * count.
     *
     * Bigger picture:
     * The mapper looks up each folder's count in this map; a folder without documents has no
     * row, so it is missing here and the mapper shows it as zero.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param organizationId the organization of the request
     * @return the number of documents filed directly in each folder that holds any
     */
    private Map<UUID, Long> countDocumentsPerFolder(UUID organizationId) {
        Map<UUID, Long> documentCounts = new HashMap<>();
        for (DocumentFolderCountProjection row : documentFolderRepository.countDocumentsPerFolder(organizationId)) {
            documentCounts.put(row.getFolderId(), row.getDocumentCount());
        }
        return documentCounts;
    }
}

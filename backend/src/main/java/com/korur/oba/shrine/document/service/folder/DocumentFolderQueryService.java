package com.korur.oba.shrine.document.service.folder;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.document.dto.response.folder.DocumentFolderResponse;
import com.korur.oba.shrine.document.entity.folder.DocumentFolder;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Read side of document folders. Every method runs in a read-only transaction.
 */
public interface DocumentFolderQueryService {

    /**
     * Lists every folder of the organization, flat and unpaged, by name with case ignored. The
     * client builds the tree from parentId. Folders follow Otak access: the caller needs the
     * role and app that reading a relation needs.
     *
     * @param user           the caller
     * @param organizationId the organization from the checked request header
     * @return the folders, each with its direct document count and last editor
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException without the role or Otak access
     */
    List<DocumentFolderResponse> list(User user, UUID organizationId);

    /**
     * Reads one folder entity of the organization, without an access check, for other services
     * of the document domain.
     *
     * @param organizationId the organization
     * @param folderId       the folder
     * @return the entity
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException DOC_NOT_003, also for a
     *         folder of another organization
     */
    DocumentFolder getEntity(UUID organizationId, UUID folderId);
}

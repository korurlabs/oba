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
 * Purpose:
 * The read side of document folders: the folder list of an organization and the lookup of one
 * folder for other services.
 *
 * Bigger picture:
 * Folders file the documents of an organization's relations. Reads are kept apart from writes so
 * every method runs in a read-only transaction, and other domains reach folders only through this
 * service, never through the repository.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-11
 * @updated 2026-12-11
 */
public interface DocumentFolderQueryService {

    /**
     * Purpose:
     * Lists every folder of the organization, flat and unpaged, by name with case ignored, each
     * with the number of documents filed directly in it and its last editor.
     *
     * Bigger picture:
     * Feeds the document library, which builds the folder tree from parentId on the client, so
     * the whole library is read in one call. Folders follow Otak access: the caller needs the
     * role and app that reading a relation needs.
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
    List<DocumentFolderResponse> list(User user, UUID organizationId);

    /**
     * Purpose:
     * Reads one folder entity of the organization, without an access check.
     *
     * Bigger picture:
     * Serves other services of the document domain, which check access themselves before they
     * act on a folder. A folder of another organization is not found, so no caller can reach it
     * through a guessed id.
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
    DocumentFolder getEntity(UUID organizationId, UUID folderId);
}

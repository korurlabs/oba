package com.korur.oba.shrine.document.service.folder;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.document.dto.request.folder.DocumentFolderCreateRequest;
import com.korur.oba.shrine.document.dto.request.folder.DocumentFolderMoveRequest;
import com.korur.oba.shrine.document.dto.request.folder.DocumentFolderRenameRequest;
import com.korur.oba.shrine.document.dto.response.folder.DocumentFolderResponse;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * The write side of document folders, kept apart from the reads in {@link DocumentFolderQueryService}.
 *
 * Bigger picture:
 * Folders file the documents of the library and have no grants of their own, so every write checks
 * Aru access, the documents app with its minimum role, and a folder of another organization answers 404.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-11
 * @updated 2026-12-11
 */
public interface DocumentFolderService {

    /**
     * Purpose:
     * Creates a folder at the root of the library or under the given parent, with the caller as
     * creator and last editor.
     *
     * Bigger picture:
     * The name is stored trimmed and must be unique among the siblings, case ignored, so a folder
     * path is never ambiguous.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param organizationId the organization from the checked request header
     * @param user           the caller
     * @param request        the name and the optional parent
     * @return the new folder, with no documents
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException without the role or Aru access
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException DOC_NOT_003 when the
     *         organization has no folder with the parent id
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException DOC_STA_003 when a
     *         sibling has the name, case ignored
     */
    DocumentFolderResponse create(UUID organizationId, User user, DocumentFolderCreateRequest request);

    /**
     * Purpose:
     * Renames a folder in place, with the caller as last editor; its parent and documents stay.
     *
     * Bigger picture:
     * The folder may keep its name or change only its case, while a name another sibling holds is
     * refused, so the folder path stays unambiguous.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param organizationId the organization from the checked request header
     * @param user           the caller
     * @param folderId       the folder to rename
     * @param request        the new name
     * @return the renamed folder
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException without the role or Aru access
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException DOC_NOT_003 when the
     *         organization has no folder with the id
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException DOC_STA_003 when
     *         another sibling has the name, case ignored
     */
    DocumentFolderResponse rename(UUID organizationId, User user, UUID folderId, DocumentFolderRenameRequest request);

    /**
     * Purpose:
     * Moves a folder, with its subfolders and documents, under another folder or to the root of
     * the library, with the caller as last editor.
     *
     * Bigger picture:
     * Moving it under its current parent again is allowed and the tree has no depth limit, but a
     * folder never moves into its own subtree, so every folder still reaches the root.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param organizationId the organization from the checked request header
     * @param user           the caller
     * @param folderId       the folder to move
     * @param request        the new parent, null for the root
     * @return the moved folder
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException without the role or Aru access
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException DOC_NOT_003 when the
     *         organization has no folder with the id or the parent id
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException DOC_VAL_006 when the
     *         new parent is the folder itself or one of its own subfolders
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException DOC_STA_003 when a
     *         folder under the new parent has its name, case ignored
     */
    DocumentFolderResponse move(UUID organizationId, User user, UUID folderId, DocumentFolderMoveRequest request);

    /**
     * Purpose:
     * Deletes an empty folder for good.
     *
     * Bigger picture:
     * A folder that still holds a subfolder or a document is refused, so nothing is lost with it;
     * the library has no recycle bin.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param organizationId the organization from the checked request header
     * @param user           the caller
     * @param folderId       the folder to delete
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException without the role or Aru access
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException DOC_NOT_003 when the
     *         organization has no folder with the id
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException DOC_STA_004 when the
     *         folder holds a subfolder or a document
     */
    void delete(UUID organizationId, User user, UUID folderId);
}

package com.korur.oba.shrine.document.repository.folder;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party
import jakarta.persistence.LockModeType;

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.document.dto.projection.folder.DocumentFolderCountProjection;
import com.korur.oba.shrine.document.entity.folder.DocumentFolder;

/**
 * Purpose:
 * Spring Data repository of shrine.document_folders.
 *
 * Bigger picture:
 * Every read is scoped to an organization, so a folder of another organization is a missing one
 * and can not leak through a guessed id.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-11
 * @updated 2026-12-11
 */
@Repository
public interface DocumentFolderRepository extends JpaRepository<DocumentFolder, UUID>,
        JpaSpecificationExecutor<DocumentFolder> {

    /**
     * Purpose:
     * Finds one folder by id within the organization of the request.
     *
     * Bigger picture:
     * The single lookup of one folder, so no caller can read a folder of another organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param id             the folder
     * @param organizationId the organization of the request
     * @return the folder, or empty
     */
    Optional<DocumentFolder> findByIdAndOrganizationId(UUID id, UUID organizationId);

    /**
     * Purpose:
     * Reads every folder of the organization, flat, by name with case ignored and then by id, so
     * the order is stable between calls.
     *
     * Bigger picture:
     * The library is read whole and the client builds the tree from parentId.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param organizationId the organization of the request
     * @return the folders
     */
    @Query("""
            SELECT f FROM DocumentFolder f
            WHERE f.organizationId = :organizationId
            ORDER BY LOWER(f.name), f.id
            """)
    List<DocumentFolder> findAllOfOrganization(@Param("organizationId") UUID organizationId);

    /**
     * Purpose:
     * Locks and reads every folder of the organization, in id order so two callers never wait on
     * each other in a cycle.
     *
     * Bigger picture:
     * A move and a delete take these locks first, so two moves can not each pass the subtree check
     * against the other's old tree and together make a loop, and a delete sees a subfolder that a
     * concurrent move put into it. Creating a folder is not blocked, since its parent reference
     * only needs a key share lock.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param organizationId the organization of the request
     * @return the folders, locked until the transaction ends
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT f FROM DocumentFolder f
            WHERE f.organizationId = :organizationId
            ORDER BY f.id
            """)
    List<DocumentFolder> findAllOfOrganizationForUpdate(@Param("organizationId") UUID organizationId);

    /**
     * Purpose:
     * Tells whether the organization has a folder directly under the given one.
     *
     * Bigger picture:
     * Lets the delete of a folder be refused while it still holds subfolders.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param organizationId the organization of the request
     * @param parentId       the folder
     * @return true when the folder holds at least one subfolder
     */
    boolean existsByOrganizationIdAndParentId(UUID organizationId, UUID parentId);

    /**
     * Purpose:
     * Counts the documents filed directly in each folder of the organization, in one grouped
     * query. A folder without documents has no row.
     *
     * Bigger picture:
     * Gives every folder row its count without a query per folder. Native, because the count is
     * an aggregate over shrine.documents; served by documents_folder_id_idx.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param organizationId the organization of the request
     * @return one row per folder that holds at least one document
     */
    @Query(value = """
            SELECT d.folder_id AS folderId, COUNT(*) AS documentCount FROM shrine.documents d
            WHERE d.organization_id = :organizationId AND d.folder_id IS NOT NULL
            GROUP BY d.folder_id
            """, nativeQuery = true)
    List<DocumentFolderCountProjection> countDocumentsPerFolder(@Param("organizationId") UUID organizationId);

    /**
     * Purpose:
     * Counts the documents filed directly in one folder of the organization.
     *
     * Bigger picture:
     * Gives a created or renamed folder its count without reading the whole library, native for
     * the same reason as {@link #countDocumentsPerFolder}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param organizationId the organization of the request
     * @param folderId       the folder
     * @return the number of documents in it, subfolders not counted
     */
    @Query(value = """
            SELECT COUNT(*) FROM shrine.documents d
            WHERE d.organization_id = :organizationId AND d.folder_id = :folderId
            """, nativeQuery = true)
    long countDocumentsInFolder(@Param("organizationId") UUID organizationId, @Param("folderId") UUID folderId);

    /**
     * Purpose:
     * Tells whether a folder under the parent has the name, case ignored.
     *
     * Bigger picture:
     * Lets a create refuse a taken sibling name before the unique index does.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param organizationId the organization of the request
     * @param parentId       the parent, or null for the root level, which Spring Data reads as IS NULL
     * @param name           the trimmed name
     * @return true when a sibling has the name
     */
    boolean existsByOrganizationIdAndParentIdAndNameIgnoreCase(UUID organizationId, UUID parentId, String name);

    /**
     * Purpose:
     * Tells whether a folder under the parent other than the given one has the name, case ignored.
     *
     * Bigger picture:
     * Lets a rename keep the folder's own name or change only its case, while a name another
     * sibling holds is refused.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @param organizationId the organization of the request
     * @param parentId       the parent, or null for the root level
     * @param name           the trimmed name
     * @param id             the folder that may hold the name
     * @return true when another sibling has the name
     */
    boolean existsByOrganizationIdAndParentIdAndNameIgnoreCaseAndIdNot(UUID organizationId, UUID parentId,
                                                                      String name, UUID id);
}

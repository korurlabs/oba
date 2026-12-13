package com.korur.oba.shrine.document.repository.folder;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party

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
}

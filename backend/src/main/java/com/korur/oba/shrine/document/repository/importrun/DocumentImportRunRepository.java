package com.korur.oba.shrine.document.repository.importrun;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.document.entity.importrun.DocumentImportRun;

/**
 * Purpose:
 * Spring Data repository of shrine.document_import_runs.
 *
 * Bigger picture:
 * The finders declared here are scoped to an organization, so a run of another organization is a
 * missing one and can not leak through a guessed id. Callers must use them and not the inherited
 * findById, which is not scoped.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-16
 * @updated 2026-12-16
 */
@Repository
public interface DocumentImportRunRepository extends JpaRepository<DocumentImportRun, UUID> {

    /**
     * Purpose:
     * Finds one run by id within the organization of the request.
     *
     * Bigger picture:
     * The single lookup of one run, so no caller can read a run of another organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     * @param id             the run
     * @param organizationId the organization of the request
     * @return the run, or empty
     */
    Optional<DocumentImportRun> findByIdAndOrganizationId(UUID id, UUID organizationId);
}

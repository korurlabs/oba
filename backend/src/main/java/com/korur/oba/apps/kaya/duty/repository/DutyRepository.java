package com.korur.oba.apps.kaya.duty.repository;

// 1. Framework-level
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.duty.entity.Duty;

/**
 * Purpose:
 * Reads and writes the duties of an organization.
 *
 * Bigger picture:
 * Every read is scoped by organization, so another organization's duty reads as missing.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-28
 */
@Repository
public interface DutyRepository extends JpaRepository<Duty, UUID>, JpaSpecificationExecutor<Duty> {

    /**
     * Purpose:
     * Finds a duty of the organization by its id.
     *
     * Bigger picture:
     * A duty of another organization is not found, the same as an unknown id, so its existence does not leak.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-27
     * @updated 2026-12-27
     * @param id             the duty id
     * @param organizationId the organization of the request
     * @return the duty, empty when the organization has no duty with that id
     */
    Optional<Duty> findByIdAndOrganizationId(UUID id, UUID organizationId);

    /**
     * Purpose:
     * Finds one page of the duties of the organization.
     *
     * Bigger picture:
     * A duty of another organization is neither on the page nor in its total, so its existence does not leak.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-28
     * @updated 2026-12-28
     * @param organizationId the organization of the request
     * @param pageable       the page to read and its order
     * @return the page of duties, empty when the organization has none on it
     */
    Page<Duty> findByOrganizationId(UUID organizationId, Pageable pageable);
}

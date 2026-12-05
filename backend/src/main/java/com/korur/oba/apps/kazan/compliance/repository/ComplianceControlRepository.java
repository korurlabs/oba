package com.korur.oba.apps.kazan.compliance.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlStatus;

/**
 * Repository interface for {@link ComplianceControl} entity database operations.
 *
 * Every lookup takes the organization of the request, so a control of another
 * organization reads as absent. The list queries sort in the database:
 * category is a PostgreSQL enum, which sorts in declaration order, and an
 * ascending sort puts null, the uncategorized controls, last.
 */
@Repository
public interface ComplianceControlRepository
        extends JpaRepository<ComplianceControl, UUID>, JpaSpecificationExecutor<ComplianceControl> {

    /**
     * Finds a control of the organization by ID.
     *
     * @param id             ID of the control
     * @param organizationId ID of the organization of the request
     * @return the control, or empty when the organization has no such control
     */
    Optional<ComplianceControl> findByIdAndOrganizationId(UUID id, UUID organizationId);

    /**
     * Finds a control of the organization by key. Keys are stored in upper case, so
     * the caller upper-cases the key it was given.
     *
     * @param key            the key, upper case, such as KCTL-23
     * @param organizationId ID of the organization of the request
     * @return the control, or empty when the organization has no control with the key
     */
    Optional<ComplianceControl> findByKeyAndOrganizationId(String key, UUID organizationId);

    /**
     * Finds all controls of the organization in display order: category, sort
     * order, then name.
     *
     * @param organizationId ID of the organization
     * @return the organization's controls
     */
    List<ComplianceControl> findByOrganizationIdOrderByCategoryAscSortOrderAscNameAsc(UUID organizationId);

    /**
     * Finds the controls of the organization with the given status, in display order.
     *
     * @param organizationId ID of the organization
     * @param status         workflow status to filter by
     * @return the matching controls
     */
    List<ComplianceControl> findByOrganizationIdAndStatusOrderByCategoryAscSortOrderAscNameAsc(
            UUID organizationId, ComplianceControlStatus status);

    /**
     * Checks whether the organization already has a control with this name.
     *
     * @param organizationId ID of the organization
     * @param name           name to look for
     * @return true when the name is taken
     */
    boolean existsByOrganizationIdAndName(UUID organizationId, String name);

    /**
     * Checks whether another control of the organization has this name, for an edit.
     *
     * @param organizationId ID of the organization
     * @param name           name to look for
     * @param id             ID of the control being edited, which is left out
     * @return true when another control has the name
     */
    boolean existsByOrganizationIdAndNameAndIdNot(UUID organizationId, String name, UUID id);
}

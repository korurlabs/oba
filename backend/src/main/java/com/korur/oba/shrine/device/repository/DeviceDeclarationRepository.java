package com.korur.oba.shrine.device.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.entity.DeviceDeclaration;

/**
 * Purpose:
 * Reads and writes the declarations in shrine.device_declarations.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@Repository
public interface DeviceDeclarationRepository extends JpaRepository<DeviceDeclaration, UUID>,
        JpaSpecificationExecutor<DeviceDeclaration> {

    /**
     * Purpose:
     * Finds the organization's declaration with the given identifier.
     *
     * Bigger picture:
     * The unique key on organization and identifier keeps it to one row.
     *
     * @param organizationId the organization
     * @param identifier     the declaration's Identifier
     * @return the declaration, empty when the organization has none with that identifier
     */
    Optional<DeviceDeclaration> findByOrganizationIdAndIdentifier(UUID organizationId, String identifier);

    /**
     * Purpose:
     * Lists every declaration of the organization in identifier order.
     *
     * Bigger picture:
     * A fixed order makes the sync token derived from the list the same on every read of the same rows.
     *
     * @param organizationId the organization
     * @return the declarations, empty when the organization has none
     */
    List<DeviceDeclaration> findByOrganizationIdOrderByIdentifierAsc(UUID organizationId);
}

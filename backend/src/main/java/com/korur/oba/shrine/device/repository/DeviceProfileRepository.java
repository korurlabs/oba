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
import com.korur.oba.shrine.device.entity.DeviceProfile;

/**
 * Purpose:
 * Reads and writes the configuration profiles of the organization's Macs. Reads are scoped by the
 * organization, so another organization's profile reads as missing.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-22
 */
@Repository
public interface DeviceProfileRepository
        extends JpaRepository<DeviceProfile, UUID>, JpaSpecificationExecutor<DeviceProfile> {

    /**
     * Purpose:
     * Finds a profile of the organization by its id.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param id             the device profile ID
     * @param organizationId the organization of the request
     * @return the profile; empty when the organization has none with the id
     */
    Optional<DeviceProfile> findByIdAndOrganizationId(UUID id, UUID organizationId);

    /**
     * Purpose:
     * Finds a profile of the organization by its PayloadIdentifier.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param organizationId the organization of the request
     * @param identifier     the PayloadIdentifier
     * @return the profile; empty when the organization has none with the identifier
     */
    Optional<DeviceProfile> findByOrganizationIdAndIdentifier(UUID organizationId, String identifier);

    /**
     * Purpose:
     * Finds every profile of the organization, ordered by display name and then by id as the tie-break.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param organizationId the organization of the request
     * @return the profiles in that order; empty when the organization has none
     */
    List<DeviceProfile> findByOrganizationIdOrderByDisplayNameAscIdAsc(UUID organizationId);
}

package com.korur.oba.apps.chat.repository;

// 1. Framework-level
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.entity.ChatSpace;
import com.korur.oba.dojo.repository.SoftDeleteRepository;

/**
 * Purpose:
 * Database access for {@link ChatSpace}.
 *
 * Bigger picture:
 * Extends {@link SoftDeleteRepository}: derived queries skip deleted spaces; WithDeleted methods still reach them.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
@Repository
public interface ChatSpaceRepository extends SoftDeleteRepository<ChatSpace, UUID> {

    /**
     * Finds the first live space of an organization in its shared order, the
     * one a general channel goes into when no space is named. The order
     * matches the one the V1_2_300 backfill used.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param organizationId ID of the organization
     * @return the space, empty when the organization has no live space
     */
    Optional<ChatSpace> findFirstByOrganizationIdOrderByPositionAscCreatedAtAscIdAsc(UUID organizationId);

    /**
     * Checks whether a live space belongs to an organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param id             ID of the space
     * @param organizationId ID of the organization
     * @return true when the space is live and of that organization
     */
    boolean existsByIdAndOrganizationId(UUID id, UUID organizationId);

    /**
     * Finds a live space of an organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param id             ID of the space
     * @param organizationId ID of the organization
     * @return the space, empty when it is deleted, unknown or of another organization
     */
    Optional<ChatSpace> findByIdAndOrganizationId(UUID id, UUID organizationId);

    /**
     * Lists the live spaces of an organization in its shared order, the ID
     * breaking ties as in the reader queries.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param organizationId ID of the organization
     * @return the spaces
     */
    List<ChatSpace> findByOrganizationIdOrderByPositionAscIdAsc(UUID organizationId);
}

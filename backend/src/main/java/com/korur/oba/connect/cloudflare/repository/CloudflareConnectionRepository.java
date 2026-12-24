package com.korur.oba.connect.cloudflare.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.cloudflare.entity.CloudflareConnection;

/**
 * Purpose:
 * Reads and writes the Cloudflare connections of the organizations.
 *
 * Bigger picture:
 * Every read on behalf of a user goes through the organization id, so a connection of another organization
 * reads as missing. The one read without an organization is the posture lookup, where the signed Access
 * application decides the organization.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Repository
public interface CloudflareConnectionRepository extends JpaRepository<CloudflareConnection, UUID>,
        JpaSpecificationExecutor<CloudflareConnection> {

    /**
     * Purpose:
     * Finds the organization's one connection.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param organizationId the organization
     * @return the connection, empty when the organization has none
     */
    Optional<CloudflareConnection> findByOrganizationId(UUID organizationId);

    /**
     * Purpose:
     * Finds the organization that connected the Access application a posture request was signed for.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param audTag     the audience of the Access JWT
     * @param teamDomain the team domain the JWT was issued by
     * @return the organization ID, empty when no organization connected that application of that team
     */
    @Query("SELECT c.organizationId FROM CloudflareConnection c WHERE c.audTag = :audTag "
            + "AND c.teamDomain = :teamDomain")
    Optional<UUID> findOrganizationIdByAudTagAndTeamDomain(@Param("audTag") String audTag,
            @Param("teamDomain") String teamDomain);
}

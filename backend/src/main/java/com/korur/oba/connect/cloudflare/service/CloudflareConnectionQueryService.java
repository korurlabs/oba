package com.korur.oba.connect.cloudflare.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.cloudflare.dto.CloudflarePosturePrincipal;
import com.korur.oba.connect.cloudflare.dto.response.CloudflareConnectionResponse;

/**
 * Purpose:
 * Reads of an organization's Cloudflare connection: the admin's view, the lookup that decides the
 * organization of a posture request, and the team name the organization's Macs enroll WARP in.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @see com.korur.oba.connect.cloudflare.service.impl.CloudflareConnectionQueryServiceImpl
 */
public interface CloudflareConnectionQueryService {

    /**
     * Purpose:
     * Lists the organization's connection, at most one.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param organizationId organization of the request
     * @return the connection, or an empty list when the organization has none
     */
    List<CloudflareConnectionResponse> listConnections(UUID organizationId);

    /**
     * Purpose:
     * Finds the connection, and with it the organization, that trusts the Access application a posture request
     * was signed for.
     *
     * Bigger picture:
     * The posture API has no organization of its own. Once the Access JWT is verified, its audience and its
     * issuer's host decide the organization whose Macs are scored; no match means the request is refused.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param teamDomain the host of the JWT's issuer, such as korur.cloudflareaccess.com
     * @param audTag     the JWT's audience
     * @return the caller of that connection with its organization, empty when no connection matches both values
     */
    Optional<CloudflarePosturePrincipal> findAccessApplication(String teamDomain, String audTag);

    /**
     * Purpose:
     * Finds the Zero Trust team name of the organization's connection: its team domain without the
     * cloudflareaccess.com suffix.
     *
     * Bigger picture:
     * Ulak enrolls the WARP client of each managed Mac in this team, so the Macs join the organization's own
     * Cloudflare account and no other.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param organizationId the organization whose Macs run WARP
     * @return the team name, such as korur; empty when the organization has no connection
     */
    Optional<String> findTeamName(UUID organizationId);
}

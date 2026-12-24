package com.korur.oba.connect.cloudflare.entity;

// 1. Framework-level

// 2. Third-party
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.entity.BaseEntity;

/**
 * Purpose:
 * One organization's link to its Cloudflare Zero Trust account, a row of connect.cloudflare_connections.
 *
 * Bigger picture:
 * Cloudflare asks Ulak for the posture of the organization's Macs through a Cloudflare Access application,
 * and Access signs each forwarded request with a JWT whose issuer is the team domain and whose audience is
 * the application's AUD tag. Both values are public, so the row holds no secret; together they decide the
 * organization a posture request is for. An organization has at most one connection, and an Access
 * application belongs to one organization. The id and the created and updated times come from
 * {@link BaseEntity}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @see com.korur.oba.connect.cloudflare.repository.CloudflareConnectionRepository
 */
@Entity
@Table(name = "cloudflare_connections", schema = "connect")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class CloudflareConnection extends BaseEntity {

    // -------------Atts-----------//

    /**
     * Access team domain in lower case, such as korur.cloudflareaccess.com; the issuer of Access's JWTs.
     */
    @Column(name = "team_domain", length = 253, nullable = false)
    private String teamDomain;

    /**
     * AUD tag of the Access application in front of the posture API, 64 lower-case hex characters.
     */
    @Column(name = "aud_tag", length = 64, nullable = false)
    private String audTag;

    /**
     * Raised by every write, so an admin who edits an older version is refused instead of overwriting a
     * newer change.
     */
    @Version
    @Column(name = "version", nullable = false)
    private long version;

    // -------------Ownership-----------//

    /**
     * Organization that owns the connection, set once on create from the request's checked organization
     * and never from a body.
     */
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    /**
     * User who created the connection; cleared when that user is deleted, the connection stays.
     */
    @Column(name = "created_by_id", nullable = true, updatable = false)
    private UUID createdById;
}

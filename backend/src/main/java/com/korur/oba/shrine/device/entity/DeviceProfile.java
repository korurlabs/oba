package com.korur.oba.shrine.device.entity;

// 1. Framework-level

// 2. Third-party
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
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
 * A configuration profile Ulak installs on the organization's Macs, a row of shrine.device_profiles.
 *
 * Bigger picture:
 * Signed once with the organization's profile signer for every Mac that receives it. A changed payload
 * raises the version, so a Mac's installed version tells whether it runs the current content.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 * @see com.korur.oba.shrine.device.repository.DeviceProfileRepository
 */
@Entity
@Table(name = "device_profiles", schema = "shrine")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class DeviceProfile extends BaseEntity {

    // -------------Atts-----------//

    /** Organization whose Macs receive the profile, set once and never from a body. */
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    /** PayloadIdentifier of the profile, unique in the organization. */
    @Column(name = "identifier", length = 255, nullable = false, updatable = false)
    private String identifier;

    /** Name the profile is shown under. */
    @Column(name = "display_name", length = 255, nullable = false)
    private String displayName;

    /** Version of the content, 1 for the first and one more for every changed payload. */
    @Column(name = "version", nullable = false)
    private int version;

    /** The profile as an XML property list, unsigned. */
    @Column(name = "payload_plist", columnDefinition = "TEXT", nullable = false)
    private String payloadPlist;

    /** Lowercase hex SHA-256 of the payload, which tells a changed payload from the same one saved again. */
    @Column(name = "payload_sha256", length = 64, nullable = false)
    private String payloadSha256;

    /** Base64 of the CMS SignedData the Macs receive. */
    @Column(name = "signed_profile_base64", columnDefinition = "TEXT", nullable = false)
    private String signedProfileBase64;
}

package com.korur.oba.shrine.device.entity;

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
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.entity.BaseEntity;

/**
 * Purpose:
 * The login profile last sent to a Mac, a row of shrine.device_login_profiles.
 *
 * Bigger picture:
 * The registration token of the profile is never kept here, only when it expires.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 * @see com.korur.oba.shrine.device.repository.DeviceLoginProfileRepository
 */
@Entity
@Table(name = "device_login_profiles", schema = "shrine")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class DeviceLoginProfile extends BaseEntity {

    // -------------Atts-----------//

    /** Organization that manages the Mac. */
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    /** The Mac; it has one row. */
    @Column(name = "device_id", nullable = false, updatable = false)
    private UUID deviceId;

    /** When a token was last asked for, set before the login server is called; null while a new one is wanted. */
    @Column(name = "requested_at", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = true)
    private Instant requestedAt;

    /** Issuer in the sent profile; null while none was sent. */
    @Column(name = "issuer", length = 512, nullable = true)
    private String issuer;

    /** Apple team in the sent profile; null while none was sent. */
    @Column(name = "team_id", length = 10, nullable = true)
    private String teamId;

    /** When the token in the sent profile stops working; null while none was sent. */
    @Column(name = "token_expires_at", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = true)
    private Instant tokenExpiresAt;

    /** The InstallProfile command that carries the profile; null while none was sent. */
    @Column(name = "last_command_id", nullable = true)
    private UUID lastCommandId;
}

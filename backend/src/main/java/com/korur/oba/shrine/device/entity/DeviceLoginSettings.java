package com.korur.oba.shrine.device.entity;

// 2. Third-party
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AllArgsConstructor;
import lombok.Builder;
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
 * Where the people of an organization sign in on their Macs, a row of shrine.device_login_settings.
 *
 * Bigger picture:
 * Without a row the organization's Macs get no login profile.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 * @see com.korur.oba.shrine.device.repository.DeviceLoginSettingsRepository
 */
@Entity
@Table(name = "device_login_settings", schema = "shrine")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class DeviceLoginSettings extends BaseEntity {

    // -------------Atts-----------//

    /** Organization whose Macs sign in there, set once and never from a body. */
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    /** Issuer address of the login server's realm, HTTPS and without a trailing slash. */
    @Column(name = "issuer", length = 512, nullable = false)
    private String issuer;

    /** Apple team that signs the login app; macOS loads the extension of this team only. */
    @Column(name = "team_id", length = 10, nullable = false)
    private String teamId;

    /**
     * Optimistic locking counter, bumped by every write, so an OWNER who changes an older copy is refused instead
     * of overwriting a newer change. A new row starts at 1, because 0 is the version of no settings.
     */
    @Version
    @Builder.Default
    @Column(name = "version", nullable = false)
    private long version = 1L;
}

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
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.entity.BaseEntity;

/**
 * Purpose:
 * One application a Mac listed in its latest InstalledApplicationList answer, a row of
 * shrine.device_installed_apps.
 *
 * Bigger picture:
 * A newer answer replaces every row of the device, so the rows are the apps the Mac has now and the read
 * time says how old the list is. Only the bundle id, name and version are kept. The id and timestamps come
 * from {@link BaseEntity}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 * @see com.korur.oba.shrine.device.repository.DeviceInstalledAppRepository
 */
@Entity
@Table(name = "device_installed_apps", schema = "shrine")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class DeviceInstalledApp extends BaseEntity {

    // -------------Atts-----------//

    /** Organization that manages the Mac, set once when the row is made and never from a body. */
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    /** Device that listed the app. */
    @Column(name = "device_id", nullable = false, updatable = false)
    private UUID deviceId;

    /** Apple's bundle identifier; null for an app the Mac lists without one. */
    @Column(name = "bundle_id", length = 255, nullable = true, updatable = false)
    private String bundleId;

    /** The app's name as the Mac lists it. */
    @Column(name = "name", length = 255, nullable = false, updatable = false)
    private String name;

    /** The version shown to users, or the build version when the app has none; null when neither is listed. */
    @Column(name = "version", length = 64, nullable = true, updatable = false)
    private String version;

    /** When Ulak read the answer that listed the app. */
    @Column(name = "collected_at", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = false,
            updatable = false)
    private Instant collectedAt;
}

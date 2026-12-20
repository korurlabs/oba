package com.korur.oba.shrine.device.entity;

// 1. Framework-level

// 2. Third-party
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;
import org.hibernate.annotations.JdbcType;
import org.hibernate.dialect.type.PostgreSQLEnumJdbcType;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.entity.SoftDeleteBaseEntity;
import com.korur.oba.shrine.device.enums.DeviceStatus;

/**
 * Purpose:
 * A Mac an organization manages through Ulak, a row of shrine.devices, known by its serial number.
 *
 * Bigger picture:
 * The row is made when Apple Business lists the Mac or when it first enrolls; the inventory fields
 * stay empty until the Mac reports them and are kept current by its check-ins. Every device belongs to one organization and is only
 * read and written within it, through
 * {@link com.korur.oba.shrine.device.repository.DeviceRepository#findByIdAndOrganizationId}, so a
 * device of another organization reads as missing. A serial number is held by one live device per
 * organization. A device is soft deleted: the organization keeps the record of a Mac it no longer
 * manages, and the serial is free for the Mac to enroll again as a new device.
 *
 * The owner is a member an admin assigns; the owner the Mac reports is kept apart as a suggestion and
 * never applied by itself, because the Mac's report is not proof of who holds it.
 *
 * The id, the created and updated times and the deleted flag come from {@link SoftDeleteBaseEntity}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-19
 * @updated 2026-12-19
 * @see com.korur.oba.shrine.device.repository.DeviceRepository
 */
@Entity
@Table(name = "devices", schema = "shrine")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class Device extends SoftDeleteBaseEntity {

    // -------------Atts-----------//

    /**
     * Organization that manages the Mac, set once when the device is made and never from a body.
     */
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    /**
     * Hardware serial number of the Mac, as Apple Business Manager and the Mac report it.
     */
    @Column(name = "serial_number", length = 64, nullable = false)
    private String serialNumber;

    /**
     * Unique device identifier the Mac reports; null until its first report.
     */
    @Column(name = "udid", length = 64, nullable = true)
    private String udid;

    /**
     * Model the Mac reports, such as Mac14,2; null until its first inventory.
     */
    @Column(name = "model", length = 100, nullable = true)
    private String model;

    /**
     * macOS version the Mac reports, such as 15.2; null until its first inventory.
     */
    @Column(name = "os_version", length = 32, nullable = true)
    private String osVersion;

    /**
     * macOS build the Mac reports, such as 24C101; null until its first inventory.
     */
    @Column(name = "os_build", length = 32, nullable = true)
    private String osBuild;

    /**
     * Name the Mac reports for itself; null until its first inventory.
     */
    @Column(name = "name", length = 255, nullable = true)
    private String name;

    /**
     * Member who uses the Mac, set only by an admin; null when no owner is assigned, and cleared when
     * that user is deleted, while the device stays.
     */
    @Column(name = "owner_user_id", nullable = true)
    private UUID ownerUserId;

    /**
     * Email of the owner the Mac reports; a suggestion an admin may confirm, never applied by itself.
     */
    @Column(name = "suggested_owner_email", length = 254, nullable = true)
    private String suggestedOwnerEmail;

    /**
     * Where the Mac stands in its management lifecycle; a new device starts PENDING.
     */
    @Builder.Default
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "status", nullable = false)
    private DeviceStatus status = DeviceStatus.PENDING;

    /**
     * Last time the Mac checked in; null before its first check-in.
     */
    @Column(name = "last_check_in_at", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = true)
    private Instant lastCheckInAt;

    // -------------Apple Business-----------//

    /**
     * When Apple Business assigned the Mac to the organization's MDM server; null for a Mac Apple
     * Business never listed. Only a listed Mac is given the enrollment profile.
     */
    @Column(name = "abm_assigned_at", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = true)
    private Instant abmAssignedAt;

    /**
     * When Apple Business removed the Mac from the MDM server; null while it is listed. The device stays,
     * and an enrolled Mac stays managed until it is unenrolled.
     */
    @Column(name = "abm_removed_at", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = true)
    private Instant abmRemovedAt;

    /**
     * When the device list last named the Mac as listed; a full read marks a Mac it did not name removed.
     */
    @Column(name = "abm_listed_at", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = true)
    private Instant abmListedAt;

    /**
     * The enrollment profile Apple reports for the Mac; null while none is assigned.
     */
    @Column(name = "abm_profile_uuid", length = 64, nullable = true)
    private String abmProfileUuid;

    /**
     * Error code of the last failed profile assignment, never Apple's text; null after a success.
     */
    @Column(name = "abm_profile_error", length = 16, nullable = true)
    private String abmProfileError;
}

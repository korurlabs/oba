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
import com.korur.oba.dojo.entity.BaseEntity;
import com.korur.oba.shrine.device.enums.DeviceCommandRequestType;
import com.korur.oba.shrine.device.enums.DeviceCommandStatus;

/**
 * Purpose:
 * One MDM command queued for a Mac, a row of shrine.device_commands, kept after it ends as the
 * device's command history.
 *
 * Bigger picture:
 * Every command belongs to one {@link DeviceEnrollment} of its device; the Mac may answer it only
 * under that identity. The payload, result and lock PIN can carry secrets of the Mac, so they are
 * stored encrypted and the class has no toString. The id and timestamps come from {@link BaseEntity}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 * @see com.korur.oba.shrine.device.repository.DeviceCommandRepository
 */
@Entity
@Table(name = "device_commands", schema = "shrine")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class DeviceCommand extends BaseEntity {

    // -------------Atts-----------//

    /** Organization that manages the Mac, set once at queueing and never from a body. */
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    /** Device the command is for. */
    @Column(name = "device_id", nullable = false, updatable = false)
    private UUID deviceId;

    /** Enrollment the command belongs to; a renewal moves an open command to the new enrollment. */
    @Column(name = "enrollment_id", nullable = false)
    private UUID enrollmentId;

    /** CommandUUID the Mac receives and answers with; unique across all organizations. */
    @Column(name = "command_uuid", nullable = false, updatable = false)
    private UUID commandUuid;

    /** Kind of command. */
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "request_type", nullable = false, updatable = false)
    private DeviceCommandRequestType requestType;

    /** Command plist sent to the Mac, encrypted. */
    @Column(name = "payload_plist_encrypted", columnDefinition = "TEXT", nullable = false, updatable = false)
    private String payloadPlistEncrypted;

    /** Where the command stands; a new command starts QUEUED. */
    @Builder.Default
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "status", nullable = false)
    private DeviceCommandStatus status = DeviceCommandStatus.QUEUED;

    /** Result plist the Mac returned, encrypted; null until it acknowledges. */
    @Column(name = "result_plist_encrypted", columnDefinition = "TEXT", nullable = true)
    private String resultPlistEncrypted;

    /** ErrorChain the Mac returned for a failed command; null otherwise. */
    @Column(name = "error_chain", columnDefinition = "TEXT", nullable = true)
    private String errorChain;

    /** PIN of a DeviceLock or EraseDevice, encrypted; null for every other command. */
    @Column(name = "lock_pin_encrypted", columnDefinition = "TEXT", nullable = true)
    private String lockPinEncrypted;

    /** User who asked for the command; null for a command Ulak queues on its own. */
    @Column(name = "requested_by_user_id", nullable = true, updatable = false)
    private UUID requestedByUserId;

    /** Identifier of the profile an InstallProfile or RemoveProfile acts on; null for other commands. */
    @Column(name = "profile_identifier", length = 255, nullable = true, updatable = false)
    private String profileIdentifier;

    /** When an offline Mac's lock, erase or unenroll is reported as overdue; null for other commands. */
    @Column(name = "deadline_at", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = true)
    private Instant deadlineAt;

    /** When the missed deadline was reported, so it is reported once; null before. */
    @Column(name = "overdue_reported_at", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = true)
    private Instant overdueReportedAt;

    /** When the Mac last fetched the command; null while it was never sent. */
    @Column(name = "sent_at", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = true)
    private Instant sentAt;

    /** When the command ended with the Mac's answer, a cancel or an expiry; null while open. */
    @Column(name = "completed_at", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = true)
    private Instant completedAt;
}

package com.korur.oba.shrine.device.repository;

// 1. Framework-level
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.entity.DeviceCommand;
import com.korur.oba.shrine.device.enums.DeviceCommandRequestType;
import com.korur.oba.shrine.device.enums.DeviceCommandStatus;

/**
 * Purpose:
 * Reads and writes the MDM commands queued for an organization's Macs. Reads on behalf of an
 * organization are scoped by it, so another organization's command reads as missing.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-22
 */
@Repository
public interface DeviceCommandRepository
        extends JpaRepository<DeviceCommand, UUID>, JpaSpecificationExecutor<DeviceCommand> {

    /**
     * Purpose:
     * Lists every command of a device of the organization, newest first.
     *
     * Bigger picture:
     * The device's command history. The id breaks a tie between commands queued at the same moment,
     * so the order is the same on every read.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param deviceId       the device ID
     * @param organizationId the organization of the request
     * @return the commands, newest first; empty when the device has none in the organization
     */
    List<DeviceCommand> findByDeviceIdAndOrganizationIdOrderByCreatedAtDescIdDesc(UUID deviceId,
            UUID organizationId);

    /**
     * Purpose:
     * Reads one page of the command history of a device of the organization, in the page's order.
     *
     * @param deviceId       the device ID
     * @param organizationId the organization of the request
     * @param pageable       the page and its order, with the id tie-break
     * @return the page of commands; empty when the device has none in the organization
     */
    Page<DeviceCommand> findByDeviceIdAndOrganizationId(UUID deviceId, UUID organizationId, Pageable pageable);

    /**
     * Purpose:
     * Tells whether an enrollment has a command of the type in one of the statuses.
     *
     * Bigger picture:
     * Called with the open statuses before an inventory command is queued: a Mac that is offline keeps
     * one waiting command of each kind instead of one more every day.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param enrollmentId the enrollment
     * @param requestType  the kind of command
     * @param statuses     the statuses that count
     * @return true when the enrollment has such a command
     */
    boolean existsByEnrollmentIdAndRequestTypeAndStatusIn(UUID enrollmentId, DeviceCommandRequestType requestType,
            Collection<DeviceCommandStatus> statuses);

    /**
     * Purpose:
     * Tells whether an enrollment has a command of the given kind for one profile in one of the given statuses.
     *
     * Bigger picture:
     * Called with the open statuses before a missing baseline profile is queued, so a Mac that reports the
     * same profile list again before it ran the install never gets a second one.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param enrollmentId      the enrollment
     * @param requestType       the kind of command, INSTALL_PROFILE
     * @param profileIdentifier the PayloadIdentifier of the profile
     * @param statuses          the statuses that count
     * @return true when the enrollment has such a command
     */
    boolean existsByEnrollmentIdAndRequestTypeAndProfileIdentifierAndStatusIn(UUID enrollmentId,
            DeviceCommandRequestType requestType, String profileIdentifier,
            Collection<DeviceCommandStatus> statuses);

    /**
     * Purpose:
     * Cancels every command of an enrollment that is still open.
     *
     * Bigger picture:
     * Runs when the enrollment ends, by enrollment and never by device, so the commands of an
     * enrollment that replaces it stay queued. A cancelled command is never sent or acknowledged.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param enrollmentId the enrollment that ended
     * @param openStatuses the statuses of a command that is still open: QUEUED, SENT and NOT_NOW
     * @param canceled     the CANCELED status
     * @param now          the time of the change
     * @return the number of commands cancelled
     */
    @Modifying(flushAutomatically = true)
    @Query("UPDATE DeviceCommand c SET c.status = :canceled, c.completedAt = :now, c.updatedAt = :now"
            + " WHERE c.enrollmentId = :enrollmentId AND c.status IN :openStatuses")
    int cancelOpenCommands(@Param("enrollmentId") UUID enrollmentId,
            @Param("openStatuses") Collection<DeviceCommandStatus> openStatuses,
            @Param("canceled") DeviceCommandStatus canceled, @Param("now") Instant now);

    /**
     * Purpose:
     * Cancels an enrollment's commands of one kind for one profile that are still waiting to be sent.
     *
     * Bigger picture:
     * Runs before a newer version of a baseline profile is queued, so an offline Mac never installs a
     * superseded version first and repeated baseline changes never build a backlog ahead of a lock or an
     * erase. A command already sent stays, as the Mac may be running it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param enrollmentId      the enrollment
     * @param requestType       the kind of command, INSTALL_PROFILE
     * @param profileIdentifier the PayloadIdentifier of the profile
     * @param waitingStatuses   the statuses of a command not yet sent: QUEUED and NOT_NOW
     * @param canceled          the CANCELED status
     * @param now               the time of the change
     * @return the number of commands cancelled
     */
    @Modifying(flushAutomatically = true)
    @Query("UPDATE DeviceCommand c SET c.status = :canceled, c.completedAt = :now, c.updatedAt = :now"
            + " WHERE c.enrollmentId = :enrollmentId AND c.requestType = :requestType"
            + " AND c.profileIdentifier = :profileIdentifier AND c.status IN :waitingStatuses")
    int cancelWaitingProfileCommands(@Param("enrollmentId") UUID enrollmentId,
            @Param("requestType") DeviceCommandRequestType requestType,
            @Param("profileIdentifier") String profileIdentifier,
            @Param("waitingStatuses") Collection<DeviceCommandStatus> waitingStatuses,
            @Param("canceled") DeviceCommandStatus canceled, @Param("now") Instant now);

    /**
     * Purpose:
     * Cancels an enrollment's commands of one kind that name no profile and are still waiting to be sent.
     *
     * Bigger picture:
     * Runs before a DeclarativeManagement is queued for a changed baseline, so a Mac that was offline through
     * several changes synchronises its declarations once. A command already sent stays.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param enrollmentId    the enrollment
     * @param requestType     the kind of command, DECLARATIVE_MANAGEMENT
     * @param waitingStatuses the statuses of a command not yet sent: QUEUED and NOT_NOW
     * @param canceled        the CANCELED status
     * @param now             the time of the change
     * @return the number of commands cancelled
     */
    @Modifying(flushAutomatically = true)
    @Query("UPDATE DeviceCommand c SET c.status = :canceled, c.completedAt = :now, c.updatedAt = :now"
            + " WHERE c.enrollmentId = :enrollmentId AND c.requestType = :requestType"
            + " AND c.profileIdentifier IS NULL AND c.status IN :waitingStatuses")
    int cancelWaitingCommands(@Param("enrollmentId") UUID enrollmentId,
            @Param("requestType") DeviceCommandRequestType requestType,
            @Param("waitingStatuses") Collection<DeviceCommandStatus> waitingStatuses,
            @Param("canceled") DeviceCommandStatus canceled, @Param("now") Instant now);

    /**
     * Purpose:
     * Moves the open commands of the given types from one enrollment of a device to the next.
     *
     * Bigger picture:
     * When a Mac enrolls again, a lock or an erase still open for its old enrollment must reach the
     * Mac under its new identity, with its deadline kept, so a stolen Mac that is restored and enrolled
     * again is still locked or wiped. The enrollments belong to the same device and organization, which
     * the command's three-column foreign key enforces.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param fromEnrollmentId the enrollment that ended
     * @param toEnrollmentId   the enrollment that became ACTIVE
     * @param openStatuses     the statuses of a command that is still open
     * @param requestTypes     the kinds of command that move
     * @param now              the time of the change
     * @return the number of commands moved
     */
    @Modifying(flushAutomatically = true)
    @Query("UPDATE DeviceCommand c SET c.enrollmentId = :toEnrollmentId, c.updatedAt = :now"
            + " WHERE c.enrollmentId = :fromEnrollmentId AND c.status IN :openStatuses"
            + " AND c.requestType IN :requestTypes")
    int moveOpenCommands(@Param("fromEnrollmentId") UUID fromEnrollmentId,
            @Param("toEnrollmentId") UUID toEnrollmentId,
            @Param("openStatuses") Collection<DeviceCommandStatus> openStatuses,
            @Param("requestTypes") Collection<DeviceCommandRequestType> requestTypes, @Param("now") Instant now);

    /**
     * Purpose:
     * Moves every open command of a renewed enrollment, and every expired one that was sent, to the
     * enrollment that renews it.
     *
     * Bigger picture:
     * After a renewal the old certificate can never report again, so the Mac answers every command
     * under its new identity. An expired command that was sent moves too, because a late
     * acknowledgement of it must still count.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param fromEnrollmentId the renewed enrollment
     * @param toEnrollmentId   the renewal that became ACTIVE
     * @param openStatuses     the statuses of a command that is still open
     * @param expired          the EXPIRED status
     * @param now              the time of the change
     * @return the number of commands moved
     */
    @Modifying(flushAutomatically = true)
    @Query("UPDATE DeviceCommand c SET c.enrollmentId = :toEnrollmentId, c.updatedAt = :now"
            + " WHERE c.enrollmentId = :fromEnrollmentId"
            + " AND (c.status IN :openStatuses OR (c.status = :expired AND c.sentAt IS NOT NULL))")
    int moveRenewedCommands(@Param("fromEnrollmentId") UUID fromEnrollmentId,
            @Param("toEnrollmentId") UUID toEnrollmentId,
            @Param("openStatuses") Collection<DeviceCommandStatus> openStatuses,
            @Param("expired") DeviceCommandStatus expired, @Param("now") Instant now);

    /**
     * Purpose:
     * Finds the command of an enrollment of the organization that a Mac's status report names.
     *
     * Bigger picture:
     * A Mac may report only on its own commands: the CommandUUID alone is unique, but looking it up
     * together with the signer's enrollment and organization means a command of another Mac, another
     * enrollment or another organization is never found, so it can neither be read nor changed.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param commandUuid    the CommandUUID the Mac reports on
     * @param enrollmentId   the signer's enrollment
     * @param organizationId the organization of the path connection
     * @return the command, or empty when the enrollment has no command with the CommandUUID
     */
    Optional<DeviceCommand> findByCommandUuidAndEnrollmentIdAndOrganizationId(UUID commandUuid, UUID enrollmentId,
            UUID organizationId);

    /**
     * Purpose:
     * Tells whether the organization has a command of the given kind with the CommandUUID a Mac reports on.
     *
     * Bigger picture:
     * Read before the device-row lock, only to decide whether a ProfileList answer needs the baseline lock
     * first; it reads no enrollment, so a report on a command a renewal takes over is recognised as well.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param commandUuid    the CommandUUID the Mac reports on
     * @param organizationId the organization of the path connection
     * @param requestType    the kind of command, PROFILE_LIST
     * @return true when the organization has such a command
     */
    boolean existsByCommandUuidAndOrganizationIdAndRequestType(UUID commandUuid, UUID organizationId,
            DeviceCommandRequestType requestType);

    /**
     * Purpose:
     * Finds the oldest command of an enrollment of the organization in one of the given statuses.
     *
     * Bigger picture:
     * The Mac runs its commands in the order they were queued. The id breaks a tie between commands
     * queued at the same moment, so the same command is chosen on every read.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param enrollmentId   the enrollment
     * @param organizationId the organization of the path connection
     * @param statuses       the statuses of a command the Mac may be given
     * @return the oldest such command, or empty when there is none
     */
    Optional<DeviceCommand> findFirstByEnrollmentIdAndOrganizationIdAndStatusInOrderByCreatedAtAscIdAsc(
            UUID enrollmentId, UUID organizationId, Collection<DeviceCommandStatus> statuses);

    /**
     * Purpose:
     * Serialises the locks and erases of one organization until the caller's transaction ends.
     *
     * Bigger picture:
     * Under READ COMMITTED parallel requests would all count the same budget and all pass; with this
     * lock they count one after another. Taken before the device-row lock, and works before any command
     * exists.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param lockKey the key of the lock, derived from the organization's ID
     * @return always 1
     */
    @Query(value = "SELECT count(*) FROM (SELECT pg_advisory_xact_lock(hashtextextended(:lockKey, 0))) AS destructive_lock",
            nativeQuery = true)
    long lockDestructiveActions(@Param("lockKey") String lockKey);

    /**
     * Purpose:
     * Counts the organization's commands of the given kinds created since a time, for the lock and erase
     * budget.
     *
     * @param organizationId the organization of the request
     * @param requestTypes   the kinds of command that count
     * @param since          the start of the budget window, inclusive
     * @return the number of commands
     */
    long countByOrganizationIdAndRequestTypeInAndCreatedAtGreaterThanEqual(UUID organizationId,
            Collection<DeviceCommandRequestType> requestTypes, Instant since);

    /**
     * Purpose:
     * Counts the organization's retirements created since a time, for the retirement budget: the
     * commands of the kind that carry a deadline, which only a retirement's removal does.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param organizationId the organization of the request
     * @param requestType    REMOVE_PROFILE
     * @param since          the start of the budget window, inclusive
     * @return the number of retirements
     */
    long countByOrganizationIdAndRequestTypeAndDeadlineAtIsNotNullAndCreatedAtGreaterThanEqual(UUID organizationId,
            DeviceCommandRequestType requestType, Instant since);

    /**
     * Purpose:
     * Tells whether an enrollment has a retirement in one of the statuses: a command of the kind that
     * carries a deadline, which only a retirement's removal does.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param enrollmentId the enrollment
     * @param requestType  REMOVE_PROFILE
     * @param statuses     the statuses that count
     * @return true when the enrollment has such a command
     */
    boolean existsByEnrollmentIdAndRequestTypeAndDeadlineAtIsNotNullAndStatusIn(UUID enrollmentId,
            DeviceCommandRequestType requestType, Collection<DeviceCommandStatus> statuses);
}

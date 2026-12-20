package com.korur.oba.shrine.device.repository;

// 1. Framework-level
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.Collection;
import java.util.List;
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
 * @updated 2026-12-20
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
}

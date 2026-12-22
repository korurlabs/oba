package com.korur.oba.shrine.device.service;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

/**
 * Purpose:
 * Brings the device baseline to every Mac Ulak manages for the organization: a changed baseline to every Mac,
 * every baseline profile to a newly enrolled Mac, and a missing one to a Mac whose profile list lacks it.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 * @see com.korur.oba.shrine.device.service.impl.DeviceBaselineDeliveryServiceImpl
 */
public interface DeviceBaselineDeliveryService {

    /**
     * Purpose:
     * Regenerates the baseline profiles and declarations from the effective baseline and queues, on every ACTIVE
     * enrollment, InstallProfile for each profile that changed and one DeclarativeManagement when a declaration
     * changed.
     *
     * Bigger picture:
     * Joins the caller's transaction, which already holds the organization's baseline lock; each Mac's device
     * row is locked after it, in device order, so a baseline change never deadlocks with an enrollment change.
     * Queueing a command cancels the same enrollment's older command for the same profile, or its older
     * DeclarativeManagement, while it is still QUEUED or NOT_NOW, so repeated changes never build a backlog
     * ahead of a lock or an erase. The commands are queued without their own push; each Mac gets one push
     * after its last command. An organization without an
     * ACTIVE enrollment gets nothing regenerated: no Mac would receive it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param organizationId the organization whose baseline changed
     * @return the number of commands queued across all Macs
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException APL_NOT_001 when a profile
     *         changed and the organization has no Apple connection to sign it with
     */
    int deliverBaseline(UUID organizationId);

    /**
     * Purpose:
     * Queues InstallProfile for every baseline profile and one DeclarativeManagement on a Mac whose enrollment
     * just became ACTIVE, and wakes it with one push.
     *
     * Bigger picture:
     * Joins the caller's transaction, which took the baseline lock and then the device-row lock and made the
     * enrollment ACTIVE.
     * The stored profiles are used, so the new Mac gets the versions the other Macs have; only when one was
     * never stored are the profiles saved from the effective baseline. A profile or a DeclarativeManagement
     * already open for the enrollment, such as one a renewed enrollment handed over, is not queued again.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param organizationId the organization that manages the Mac
     * @param deviceId       the device ID
     * @param enrollmentId   the enrollment that just became ACTIVE
     * @return the number of commands queued
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException APL_NOT_001 when a profile
     *         was never stored and the organization has no Apple connection to sign it with
     */
    int deliverToNewMac(UUID organizationId, UUID deviceId, UUID enrollmentId);

    /**
     * Purpose:
     * Queues InstallProfile for each baseline profile the Mac's reported profile list lacks, unless an install
     * of it is still open for the enrollment.
     *
     * Bigger picture:
     * Called with the Mac's ProfileList answer in the check-in transaction, which holds the device-row lock and,
     * when a baseline profile was never stored, the baseline lock taken before it by
     * {@link #lockBaselineWhileProfilesMissing(UUID)}, so the profiles are stored under the baseline lock only.
     * This heals a Mac enrolled before the profiles were delivered on enrollment, and one that lost a profile.
     * The open install (QUEUED, NOT_NOW or SENT) keeps a Mac that reports daily from piling up installs. No push
     * is requested: the Mac is in a command session and fetches the install right after this answer.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param organizationId              the organization that manages the Mac
     * @param deviceId                    the device ID
     * @param enrollmentId                the Mac's ACTIVE enrollment
     * @param installedProfileIdentifiers the PayloadIdentifiers the Mac reported as installed
     * @return the number of installs queued
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException APL_NOT_001 when a profile
     *         was never stored and the organization has no Apple connection to sign it with
     */
    int deliverMissingProfiles(UUID organizationId, UUID deviceId, UUID enrollmentId,
            List<String> installedProfileIdentifiers);

    /**
     * Purpose:
     * Takes the organization's baseline lock until the caller's transaction ends.
     *
     * Bigger picture:
     * Called before the device-row lock by a TokenUpdate that may promote an enrollment, because the promotion
     * queues the baseline profiles: a baseline change running meanwhile finishes first, so the Mac gets the new
     * payloads, and two first stores of the profiles never collide. The lock comes before the device-row lock on
     * every path, so no order can deadlock.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param organizationId the organization whose baseline is locked
     */
    void lockBaseline(UUID organizationId);

    /**
     * Purpose:
     * Takes the organization's baseline lock until the caller's transaction ends, but only while a baseline
     * profile was never stored.
     *
     * Bigger picture:
     * Called before the device-row lock with a Mac's ProfileList answer, which stores the profiles when one is
     * missing; storing them under the baseline lock keeps parallel answers and a baseline change from inserting
     * the same profile at once or deadlocking. Profiles are never deleted, so once all are stored no answer
     * takes the lock again.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param organizationId the organization that manages the Mac
     * @return true when a profile was missing and the lock was taken
     */
    boolean lockBaselineWhileProfilesMissing(UUID organizationId);
}

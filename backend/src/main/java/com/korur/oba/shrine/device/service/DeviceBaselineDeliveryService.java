package com.korur.oba.shrine.device.service;

// 3. Java SDK
import java.util.UUID;

/**
 * Purpose:
 * Brings a changed device baseline to every Mac Ulak manages for the organization.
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
}

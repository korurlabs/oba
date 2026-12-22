package com.korur.oba.shrine.device.scheduler;

// 1. Framework-level
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.logging.constant.LoggingConstant;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.mdc.LoggingMdc;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.time.BusinessCalendar;
import com.korur.oba.shrine.device.constant.DevicePackageConstant;
import com.korur.oba.shrine.device.constant.scheduler.UlakCompanyPortalSchedulerLogConstant;
import com.korur.oba.shrine.device.dto.projection.DevicePackageTargetProjection;
import com.korur.oba.shrine.device.service.DevicePackageQueryService;
import com.korur.oba.shrine.device.service.DevicePackageService;

/**
 * Purpose:
 * Installs Company Portal on every enrolled Mac of each organization that registered its package.
 *
 * Bigger picture:
 * Company Portal carries Microsoft's Platform SSO extension, so a Mac without it cannot sign in with the
 * organization's Microsoft account. Every run queues InstallEnterpriseApplication for the Macs never sent
 * the organization's current file: a newly enrolled Mac, a Mac enrolled again after a wipe, and every Mac
 * after a new file is registered. It only queues, at most one batch per run; each Mac is queued in its own
 * transaction and its failure is caught, so one broken Mac never stops the rest. Each Mac is checked again
 * under its device lock before it is queued, so two overlapping runs, such as on two API pods during a
 * deploy, queue its file once.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@Component
@RequiredArgsConstructor
public class UlakCompanyPortalScheduler {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(UlakCompanyPortalScheduler.class);

    private final DevicePackageQueryService devicePackageQueryService;
    private final DevicePackageService devicePackageService;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Queues Company Portal for one batch of enrolled Macs that still need it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     */
    @Scheduled(cron = DevicePackageConstant.ROLLOUT_CRON, zone = BusinessCalendar.SCHEDULER_ZONE_ID)
    public void installCompanyPortal() {
        // One request id for the whole run, so its log lines can be read together as one job.
        LoggingMdc.putManaged(LoggingConstant.KEY_REQUEST_ID, UUID.randomUUID().toString());
        try {
            // Record the start of the run.
            loggingService.observe(LOG_PREFIX, LogLayer.SCHEDULER,
                    UlakCompanyPortalSchedulerLogConstant.ROLLOUT_STARTING);
            // The enrolled Macs never sent their organization's current Company Portal file.
            List<DevicePackageTargetProjection> macsMissingCompanyPortal = findMacsMissingCompanyPortal();
            // Queue each Mac on its own, so one broken Mac never stops the rest of the batch.
            installOnEach(macsMissingCompanyPortal);
        } finally {
            // The scheduler thread is reused, so the next job must not log under this run's request id.
            LoggingMdc.clearManagedContext();
        }
    }

    /** The Macs that still need Company Portal; none when the read fails, which is logged as an error. */
    private List<DevicePackageTargetProjection> findMacsMissingCompanyPortal() {
        try {
            return devicePackageQueryService.listMacsMissingPackage(DevicePackageConstant.COMPANY_PORTAL_IDENTIFIER,
                    DevicePackageConstant.ROLLOUT_BATCH_SIZE);
        } catch (RuntimeException e) {
            // rule-10-no-op -- reason: logged as an error for the alerting on error logs; a scheduled job has no
            // caller to rethrow to, and the next run reads again.
            loggingService.error(LOG_PREFIX, LogLayer.SCHEDULER,
                    UlakCompanyPortalSchedulerLogConstant.ROLLOUT_NOT_READ, e);
            return List.of();
        }
    }

    /**
     * Queues the install for each Mac that still needs it and logs how many were queued, skipped and failed.
     */
    private void installOnEach(List<DevicePackageTargetProjection> macsMissingCompanyPortal) {
        int queued = 0;
        int skipped = 0;
        int failed = 0;
        // Each Mac gets its own command in its own transaction, checked again under its device lock.
        for (DevicePackageTargetProjection target : macsMissingCompanyPortal) {
            try {
                boolean queuedNow = devicePackageService.installMissingPackage(target.getOrganizationId(),
                        target.getDeviceId(), target.getPackageId());
                // A Mac another run queued since it was listed is skipped, so its file is queued once.
                if (queuedNow) {
                    queued++;
                } else {
                    skipped++;
                }
            } catch (ApplicationException e) {
                failed++;
                // rule-10-no-op -- reason: the refusal was logged where it was thrown, such as a Mac that lost its
                // enrollment since it was listed; the other Macs must still be queued, and the next run finds
                // this one again if it still needs Company Portal.
                loggingService.warn(LOG_PREFIX, LogLayer.SCHEDULER,
                        UlakCompanyPortalSchedulerLogConstant.ROLLOUT_REFUSED,
                        target.getDeviceId(), target.getOrganizationId(), e.getErrorCode());
            } catch (RuntimeException e) {
                failed++;
                // rule-10-no-op -- reason: logged as an error for the alerting on error logs; a scheduled job has
                // no caller to rethrow to, the other Macs must still be queued, and the next run finds this one
                // again.
                loggingService.error(LOG_PREFIX, LogLayer.SCHEDULER,
                        UlakCompanyPortalSchedulerLogConstant.ROLLOUT_FAILED,
                        e, target.getDeviceId(), target.getOrganizationId());
            }
        }
        loggingService.info(LOG_PREFIX, LogLayer.SCHEDULER, UlakCompanyPortalSchedulerLogConstant.ROLLOUT_COMPLETED,
                macsMissingCompanyPortal.size(), queued, skipped, failed);
    }
}

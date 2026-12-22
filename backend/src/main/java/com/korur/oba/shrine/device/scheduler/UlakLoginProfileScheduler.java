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
import com.korur.oba.shrine.device.constant.DeviceLoginProfileConstant;
import com.korur.oba.shrine.device.constant.scheduler.UlakLoginProfileSchedulerLogConstant;
import com.korur.oba.shrine.device.dto.projection.DeviceLoginProfileTargetProjection;
import com.korur.oba.shrine.device.service.DeviceLoginProfileDeliveryService;
import com.korur.oba.shrine.device.service.DeviceLoginProfileQueryService;

/**
 * Purpose:
 * Sends every enrolled Mac that has the login app its login profile.
 *
 * Bigger picture:
 * Every run takes one batch of Macs without a working profile: a Mac that just got the app, a Mac set up again,
 * a Mac whose token expired unused, and every Mac after the organization changed its login settings. One broken
 * Mac never stops the rest.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@Component
@RequiredArgsConstructor
public class UlakLoginProfileScheduler {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(UlakLoginProfileScheduler.class);

    private final DeviceLoginProfileQueryService deviceLoginProfileQueryService;
    private final DeviceLoginProfileDeliveryService deviceLoginProfileDeliveryService;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Sends one batch of login profiles.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     */
    @Scheduled(cron = DeviceLoginProfileConstant.DELIVERY_CRON, zone = BusinessCalendar.SCHEDULER_ZONE_ID)
    public void deliverLoginProfiles() {
        // One request id for the whole run, so its log lines can be read together as one job.
        LoggingMdc.putManaged(LoggingConstant.KEY_REQUEST_ID, UUID.randomUUID().toString());
        try {
            loggingService.observe(LOG_PREFIX, LogLayer.SCHEDULER,
                    UlakLoginProfileSchedulerLogConstant.ROLLOUT_STARTING);
            // The Macs that have the app and no working profile.
            List<DeviceLoginProfileTargetProjection> macs = findMacs();
            // Each Mac on its own, so one broken Mac never stops the rest of the batch.
            deliverToEach(macs);
        } finally {
            // The scheduler thread is reused, so the next job must not log under this run's request id.
            LoggingMdc.clearManagedContext();
        }
    }

    /** The Macs of this run; none when the read fails, which is logged as an error. */
    private List<DeviceLoginProfileTargetProjection> findMacs() {
        try {
            return deviceLoginProfileQueryService.listMacsMissingLoginProfile(
                    DeviceLoginProfileConstant.DELIVERY_BATCH_SIZE);
        } catch (RuntimeException e) {
            // rule-10-no-op -- reason: logged as an error for the alerting on error logs; a scheduled job has no
            // caller to rethrow to, and the next run reads again.
            loggingService.error(LOG_PREFIX, LogLayer.SCHEDULER,
                    UlakLoginProfileSchedulerLogConstant.ROLLOUT_NOT_READ, e);
            return List.of();
        }
    }

    /** Delivers to each Mac and logs how many were queued, skipped and failed. */
    private void deliverToEach(List<DeviceLoginProfileTargetProjection> macs) {
        int queued = 0;
        int skipped = 0;
        int failed = 0;
        for (DeviceLoginProfileTargetProjection mac : macs) {
            try {
                boolean queuedNow = deviceLoginProfileDeliveryService.deliverLoginProfile(mac.getOrganizationId(),
                        mac.getDeviceId());
                // A Mac another run claimed since it was listed is skipped.
                if (queuedNow) {
                    queued++;
                } else {
                    skipped++;
                }
            } catch (ApplicationException e) {
                failed++;
                // rule-10-no-op -- reason: the cause was logged where it was thrown; the other Macs must still be
                // served, and a later run finds this one again.
                loggingService.warn(LOG_PREFIX, LogLayer.SCHEDULER,
                        UlakLoginProfileSchedulerLogConstant.ROLLOUT_REFUSED, mac.getDeviceId(),
                        mac.getOrganizationId(), e.getErrorCode());
            } catch (RuntimeException e) {
                failed++;
                // rule-10-no-op -- reason: logged as an error for the alerting on error logs; the other Macs must
                // still be served, and a later run finds this one again.
                loggingService.error(LOG_PREFIX, LogLayer.SCHEDULER,
                        UlakLoginProfileSchedulerLogConstant.ROLLOUT_FAILED, e, mac.getDeviceId(),
                        mac.getOrganizationId());
            }
        }
        loggingService.info(LOG_PREFIX, LogLayer.SCHEDULER, UlakLoginProfileSchedulerLogConstant.ROLLOUT_COMPLETED,
                macs.size(), queued, skipped, failed);
    }
}

package com.korur.oba.shrine.device.scheduler;

// 1. Framework-level
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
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
import com.korur.oba.shrine.device.constant.scheduler.UlakRequiredAppSchedulerLogConstant;
import com.korur.oba.shrine.device.dto.projection.DevicePackageTargetProjection;
import com.korur.oba.shrine.device.service.DevicePackageQueryService;
import com.korur.oba.shrine.device.service.DevicePackageService;

/**
 * Purpose:
 * Installs every missing or outdated required app on every enrolled Mac.
 *
 * Bigger picture:
 * Every run queues InstallEnterpriseApplication for the Macs that miss a required app of their organization, as
 * {@link DevicePackageQueryService#listMacsMissingRequiredApps} decides: a Mac whose app list, under its current
 * enrollment or one it renews, already shows the app landed, in the registered version or a newer numeric one, is
 * not sent the file. It queues at most one batch per run, each install in its own transaction with its failure
 * caught, so one broken Mac never stops the rest. Each Mac is checked again under its device lock before it is
 * queued, so two overlapping runs, such as on two API pods during a deploy, queue one file once; this per-device
 * lock replaces a lock on the whole job, as in the other Ulak schedulers.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
@Component
@RequiredArgsConstructor
public class UlakRequiredAppScheduler {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(UlakRequiredAppScheduler.class);

    private final DevicePackageQueryService devicePackageQueryService;
    private final DevicePackageService devicePackageService;
    private final LoggingService loggingService;
    private final Clock clock;

    /**
     * Purpose:
     * Queues one batch of installs of the required apps enrolled Macs still miss.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     */
    @Scheduled(cron = DevicePackageConstant.ROLLOUT_CRON, zone = BusinessCalendar.SCHEDULER_ZONE_ID)
    public void installRequiredApps() {
        // One request id for the whole run, so its log lines can be read together as one job.
        LoggingMdc.putManaged(LoggingConstant.KEY_REQUEST_ID, UUID.randomUUID().toString());
        try {
            // Record the start of the run.
            loggingService.observe(LOG_PREFIX, LogLayer.SCHEDULER,
                    UlakRequiredAppSchedulerLogConstant.ROLLOUT_STARTING);
            // One cutoff for the whole run: an install answered before it is sent again when it failed or the
            // registered version is not listed, and the list and the check under the lock judge each Mac by the
            // same time.
            Instant retryBefore = Instant.now(clock).minus(DevicePackageConstant.INSTALL_RETRY_INTERVAL);
            // The enrolled Macs that miss a required app of their organization, one entry per app.
            List<DevicePackageTargetProjection> missingInstalls = findMissingInstalls(retryBefore);
            // Queue each install on its own, so one broken Mac never stops the rest of the batch.
            queueMissingInstalls(missingInstalls, retryBefore);
        } finally {
            // The scheduler thread is reused, so the next job must not log under this run's request id.
            LoggingMdc.clearManagedContext();
        }
    }

    /**
     * Purpose:
     * Reads one batch of the installs enrolled Macs still miss; none when the read fails, which is logged as an
     * error.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param retryBefore an install answered before this time is sent again when it failed or the registered
     *                    version is not listed
     * @return the Macs with the package each still needs; empty when the read failed
     */
    private List<DevicePackageTargetProjection> findMissingInstalls(Instant retryBefore) {
        loggingService.observe(LOG_PREFIX, LogLayer.SCHEDULER, UlakRequiredAppSchedulerLogConstant.STEP_STARTING,
                "findMissingInstalls");
        List<DevicePackageTargetProjection> missingInstalls = List.of();
        // A failed read ends this run without queueing; the next run reads again.
        try {
            missingInstalls = devicePackageQueryService.listMacsMissingRequiredApps(retryBefore,
                    DevicePackageConstant.ROLLOUT_BATCH_SIZE);
        } catch (RuntimeException e) {
            // rule-10-no-op -- reason: logged as an error for the alerting on error logs; a scheduled job has no
            // caller to rethrow to, and the next run reads again.
            loggingService.error(LOG_PREFIX, LogLayer.SCHEDULER,
                    UlakRequiredAppSchedulerLogConstant.ROLLOUT_NOT_READ, e);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SCHEDULER, UlakRequiredAppSchedulerLogConstant.STEP_FINISHED,
                "findMissingInstalls");
        return missingInstalls;
    }

    /**
     * Purpose:
     * Queues each missing install in its own transaction and logs how many were queued, skipped and failed.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param missingInstalls the Macs with the package each still needs
     * @param retryBefore     the cutoff of this run, so the check under the lock agrees with the list
     */
    private void queueMissingInstalls(List<DevicePackageTargetProjection> missingInstalls, Instant retryBefore) {
        loggingService.observe(LOG_PREFIX, LogLayer.SCHEDULER, UlakRequiredAppSchedulerLogConstant.STEP_STARTING,
                "queueMissingInstalls");
        int queued = 0;
        int skipped = 0;
        int failed = 0;
        // Each install gets its own command in its own transaction, checked again under its device lock.
        for (DevicePackageTargetProjection target : missingInstalls) {
            try {
                boolean queuedNow = devicePackageService.installMissingRequiredApp(target.getOrganizationId(),
                        target.getDeviceId(), target.getPackageId(), retryBefore);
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
                // this one again if it still misses the app.
                loggingService.warn(LOG_PREFIX, LogLayer.SCHEDULER,
                        UlakRequiredAppSchedulerLogConstant.ROLLOUT_REFUSED,
                        target.getDeviceId(), target.getPackageId(), e.getErrorCode());
            } catch (RuntimeException e) {
                failed++;
                // rule-10-no-op -- reason: logged as an error for the alerting on error logs; a scheduled job has
                // no caller to rethrow to, the other Macs must still be queued, and the next run finds this one
                // again.
                loggingService.error(LOG_PREFIX, LogLayer.SCHEDULER,
                        UlakRequiredAppSchedulerLogConstant.ROLLOUT_FAILED,
                        e, target.getDeviceId(), target.getPackageId());
            }
        }
        // The outcome of the run is a business event, so it is logged once at info.
        loggingService.info(LOG_PREFIX, LogLayer.SCHEDULER, UlakRequiredAppSchedulerLogConstant.ROLLOUT_COMPLETED,
                missingInstalls.size(), queued, skipped, failed);
        loggingService.observe(LOG_PREFIX, LogLayer.SCHEDULER, UlakRequiredAppSchedulerLogConstant.STEP_FINISHED,
                "queueMissingInstalls");
    }
}

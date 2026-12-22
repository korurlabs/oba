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

// 4. Internal
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.time.BusinessCalendar;
import com.korur.oba.shrine.device.constant.DeviceInventoryConstant;
import com.korur.oba.shrine.device.constant.scheduler.UlakDeviceInventorySchedulerLogConstant;
import com.korur.oba.shrine.device.entity.DeviceEnrollment;
import com.korur.oba.shrine.device.service.DeviceEnrollmentQueryService;
import com.korur.oba.shrine.device.service.DeviceInventoryService;

/**
 * Purpose:
 * Asks every managed Mac for its inventory once a day: DeviceInformation, SecurityInfo,
 * InstalledApplicationList and ProfileList.
 *
 * Bigger picture:
 * Runs every hour and queues for the enrollments that are due, at most one batch per run, so a new
 * enrollment is asked within the hour and a large fleet is spread over several runs instead of holding
 * the scheduler thread. It only queues: the Mac fetches the commands when it connects, so no call to
 * Apple happens here and no row lock is held beyond one device's short transaction. Each device is
 * queued in its own transaction and its failure is caught, so one broken device never stops the rest.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-22
 */
@Component
@RequiredArgsConstructor
public class UlakDeviceInventoryScheduler {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(UlakDeviceInventoryScheduler.class);

    private final DeviceEnrollmentQueryService deviceEnrollmentQueryService;
    private final DeviceInventoryService deviceInventoryService;
    private final LoggingService loggingService;
    private final Clock clock;

    /**
     * Purpose:
     * Queues the inventory commands of one batch of due enrollments.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Scheduled(cron = "${scheduling.ulak-device-inventory.cron:0 20 * * * *}",
            zone = BusinessCalendar.SCHEDULER_ZONE_ID)
    public void queueDueInventory() {
        // A Mac asked within the last day is not asked again yet.
        Instant askedBefore = Instant.now(clock).minus(DeviceInventoryConstant.INVENTORY_INTERVAL);
        List<DeviceEnrollment> dueEnrollments = deviceEnrollmentQueryService.listDueForInventory(askedBefore,
                DeviceInventoryConstant.INVENTORY_BATCH_SIZE);
        // Queue each due Mac on its own, so one broken device never stops the rest of the batch.
        queueEnrollments(dueEnrollments);
    }

    /**
     * Purpose:
     * Queues the inventory commands of each given enrollment and logs how many were queued and how many failed.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    private void queueEnrollments(List<DeviceEnrollment> dueEnrollments) {
        if (dueEnrollments.isEmpty()) {
            return;
        }
        loggingService.info(LOG_PREFIX, LogLayer.SCHEDULER,
                UlakDeviceInventorySchedulerLogConstant.INVENTORY_RUN_STARTED, dueEnrollments.size());
        int commandsQueued = 0;
        int failed = 0;
        for (DeviceEnrollment enrollment : dueEnrollments) {
            try {
                commandsQueued += deviceInventoryService.queueInventory(enrollment.getOrganizationId(),
                        enrollment.getDeviceId());
            } catch (RuntimeException exception) {
                // Nothing expected fails here, so it is logged with its stack trace and the next Mac is asked;
                // the device stays due and is tried again in the next run.
                failed++;
                loggingService.error(LOG_PREFIX, LogLayer.SCHEDULER,
                        UlakDeviceInventorySchedulerLogConstant.INVENTORY_DEVICE_FAILED, exception,
                        enrollment.getDeviceId());
            }
        }
        loggingService.info(LOG_PREFIX, LogLayer.SCHEDULER,
                UlakDeviceInventorySchedulerLogConstant.INVENTORY_RUN_COMPLETED, dueEnrollments.size(), commandsQueued,
                failed);
    }
}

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
import com.korur.oba.apps.kazan.ticket.enums.IncidentOutcome;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.time.BusinessCalendar;
import com.korur.oba.shrine.device.constant.DeviceRenewalConstant;
import com.korur.oba.shrine.device.constant.scheduler.UlakDeviceRenewalSchedulerLogConstant;
import com.korur.oba.shrine.device.entity.DeviceEnrollment;
import com.korur.oba.shrine.device.service.DeviceCertificateExpiryAlertService;
import com.korur.oba.shrine.device.service.DeviceEnrollmentQueryService;

/**
 * Purpose:
 * The daily run over Mac identity certificates.
 *
 * Bigger picture:
 * A Mac whose identity certificate ends is refused at every check-in and drops out of management, so
 * every ACTIVE enrollment within 14 days of its end with no renewal under way is reported as a ticket
 * of its organization. Each report runs in its own transaction, so one organization without a board
 * for Ulak incidents never stops the reports of the others. A refusal of the report was logged where it
 * was thrown and is noted here at warn; only an unexpected failure is logged here at error.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-21
 */
@Component
@RequiredArgsConstructor
public class UlakDeviceRenewalScheduler {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(UlakDeviceRenewalScheduler.class);

    private final DeviceEnrollmentQueryService deviceEnrollmentQueryService;
    private final DeviceCertificateExpiryAlertService deviceCertificateExpiryAlertService;
    private final Clock clock;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Reports every Mac identity that ends within 14 days with no renewal under way.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Scheduled(cron = DeviceRenewalConstant.RUN_CRON, zone = BusinessCalendar.SCHEDULER_ZONE_ID)
    public void reportEndingIdentities() {
        // The window ends 14 days from now.
        Instant endsBefore = clock.instant().plus(DeviceRenewalConstant.EXPIRY_ALERT_LEAD);
        // The ACTIVE enrollments ending in the window that no renewal replaces.
        List<DeviceEnrollment> ending = findEndingEnrollments(endsBefore);
        // One ticket per Mac; a failed report is logged and the others still run.
        reportEach(ending, endsBefore);
    }

    private List<DeviceEnrollment> findEndingEnrollments(Instant endsBefore) {
        try {
            return deviceEnrollmentQueryService.listEndingWithoutRenewal(endsBefore);
        } catch (RuntimeException e) {
            // rule-10-no-op -- reason: logged as an error for the alerting on error logs; a scheduled job
            // has no caller to rethrow to, and the next daily run reads again.
            loggingService.error(LOG_PREFIX, LogLayer.SCHEDULER, UlakDeviceRenewalSchedulerLogConstant.EXPIRING_NOT_READ,
                    e, endsBefore);
            return List.of();
        }
    }

    private void reportEach(List<DeviceEnrollment> ending, Instant endsBefore) {
        int created = 0;
        int failed = 0;
        for (DeviceEnrollment enrollment : ending) {
            try {
                IncidentOutcome outcome = deviceCertificateExpiryAlertService.reportEndingEnrollment(enrollment);
                if (outcome == IncidentOutcome.CREATED) {
                    created++;
                }
            } catch (ApplicationException e) {
                failed++;
                // rule-10-no-op -- reason: the refusal was logged where it was thrown, such as an organization
                // without a board for Ulak incidents; the other Macs must still be reported, and the next
                // daily run finds this one again.
                loggingService.warn(LOG_PREFIX, LogLayer.SCHEDULER,
                        UlakDeviceRenewalSchedulerLogConstant.EXPIRY_REPORT_REFUSED, enrollment.getId(),
                        enrollment.getOrganizationId(), e.getErrorCode());
            } catch (RuntimeException e) {
                failed++;
                // rule-10-no-op -- reason: logged as an error for the alerting on error logs; a scheduled job
                // has no caller to rethrow to, the other Macs must still be reported, and the next daily run
                // finds this one again.
                loggingService.error(LOG_PREFIX, LogLayer.SCHEDULER,
                        UlakDeviceRenewalSchedulerLogConstant.EXPIRY_REPORT_FAILED, e, enrollment.getId(),
                        enrollment.getOrganizationId());
            }
        }
        loggingService.info(LOG_PREFIX, LogLayer.SCHEDULER, UlakDeviceRenewalSchedulerLogConstant.EXPIRY_RUN_COMPLETED,
                endsBefore, ending.size(), created, failed);
    }
}

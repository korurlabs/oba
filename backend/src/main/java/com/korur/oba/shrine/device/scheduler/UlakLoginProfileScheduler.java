package com.korur.oba.shrine.device.scheduler;

// 1. Framework-level
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.keycloak.exception.ExceptionDomainKeycloakError;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.logging.constant.LoggingConstant;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.mdc.LoggingMdc;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.time.BusinessCalendar;
import com.korur.oba.shrine.device.constant.DeviceLoginProfileConstant;
import com.korur.oba.shrine.device.constant.scheduler.UlakLoginProfileSchedulerLogConstant;
import com.korur.oba.shrine.device.dto.projection.DeviceAppListTargetProjection;
import com.korur.oba.shrine.device.dto.projection.DeviceLoginProfileTargetProjection;
import com.korur.oba.shrine.device.service.DeviceInventoryService;
import com.korur.oba.shrine.device.service.DeviceLoginProfileDeliveryService;
import com.korur.oba.shrine.device.service.DeviceLoginProfileQueryService;
import com.korur.oba.shrine.device.service.DeviceLoginProfileService;

/**
 * Purpose:
 * Sends every enrolled Mac that has the login app its login profile.
 *
 * Bigger picture:
 * Every run takes one batch of Macs without a working profile, across every organization with login settings: a
 * Mac that just got the app, a Mac set up again, a Mac whose token expired unused, and every Mac after its
 * organization changed its login settings. Each Mac is delivered on its own with its failure caught, so one broken
 * Mac never stops the rest. Each Mac is claimed under its device lock right before its token is asked for, so two
 * overlapping runs, such as on two API pods during a deploy, never ask for two tokens for one Mac. The claim also
 * keeps a failed Mac off the list for the request interval, so newer Macs move up. A login server that refuses
 * the identity of one Mac with 400 (KCK_UPS_005) or sends an unreadable answer fails only that Mac. Once this
 * server refuses an organization, its other Macs of the run are claimed without a token request. Once the login
 * server is not set up, refuses the service account (any refused sign-in, or a 401, 403, 404, 429 or other refusal
 * of the token request, KCK_UPS_003), answers 5xx or cannot be reached, the run stops and the next run tries
 * again, so the one scheduler thread is never held for a whole batch of timeouts. A Mac lists its apps once a
 * day, and the profile waits for that list to name the login app, so each run first asks the Macs that just
 * accepted the app for their apps; a failure there never stops the profiles of the run.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-25
 */
@Component
@RequiredArgsConstructor
public class UlakLoginProfileScheduler {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(UlakLoginProfileScheduler.class);

    private final DeviceLoginProfileQueryService deviceLoginProfileQueryService;
    private final DeviceLoginProfileDeliveryService deviceLoginProfileDeliveryService;
    private final DeviceLoginProfileService deviceLoginProfileService;
    private final DeviceInventoryService deviceInventoryService;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Asks the Macs that just accepted the login app for their apps, then sends one batch of login profiles.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-25
     */
    @Scheduled(cron = DeviceLoginProfileConstant.DELIVERY_CRON, zone = BusinessCalendar.SCHEDULER_ZONE_ID)
    public void deliverLoginProfiles() {
        // One request id for the whole run, so its log lines can be read together as one job.
        LoggingMdc.putManaged(LoggingConstant.KEY_REQUEST_ID, UUID.randomUUID().toString());
        try {
            // Record the start of the run.
            loggingService.observe(LOG_PREFIX, LogLayer.SCHEDULER,
                    UlakLoginProfileSchedulerLogConstant.ROLLOUT_STARTING);
            // The Macs that just accepted the login app and have not listed it yet.
            List<DeviceAppListTargetProjection> macsToAsk = findMacsToAskForTheirApps();
            // Each is asked for its apps now, so a later run can send its profile without waiting for the daily
            // list.
            askEachMacForItsApps(macsToAsk);
            // The Macs that have the app and no working profile.
            List<DeviceLoginProfileTargetProjection> macs = findMacsMissingProfile();
            // Each Mac on its own, so one broken Mac never stops the rest of the batch.
            deliverToEachMac(macs);
        } finally {
            // The scheduler thread is reused, so the next job must not log under this run's request id.
            LoggingMdc.clearManagedContext();
        }
    }

    /**
     * Purpose:
     * Reads one batch of the Macs that need a login profile; none when the read fails, which is logged as an
     * error.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-25
     * @return the Macs of this run; empty when the read failed
     */
    private List<DeviceLoginProfileTargetProjection> findMacsMissingProfile() {
        loggingService.observe(LOG_PREFIX, LogLayer.SCHEDULER, UlakLoginProfileSchedulerLogConstant.STEP_STARTING,
                "findMacsMissingProfile");
        List<DeviceLoginProfileTargetProjection> macs = List.of();
        // A failed read ends this run without a token asked for; the next run reads again.
        try {
            macs = deviceLoginProfileQueryService.listMacsMissingLoginProfile(
                    DeviceLoginProfileConstant.DELIVERY_BATCH_SIZE);
        } catch (RuntimeException e) {
            // rule-10-no-op -- reason: logged as an error for the alerting on error logs; a scheduled job has no
            // caller to rethrow to, and the next run reads again.
            loggingService.error(LOG_PREFIX, LogLayer.SCHEDULER,
                    UlakLoginProfileSchedulerLogConstant.ROLLOUT_NOT_READ, e);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SCHEDULER, UlakLoginProfileSchedulerLogConstant.STEP_FINISHED,
                "findMacsMissingProfile");
        return macs;
    }

    /**
     * Purpose:
     * Delivers the profile of each Mac on its own and logs how many were queued, skipped and failed. The Macs of an
     * organization this server may not register are claimed without a token request after the first refusal, and
     * the run stops when the login server is not set up or cannot serve anyone.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-25
     * @param macs the Macs of this run
     */
    private void deliverToEachMac(List<DeviceLoginProfileTargetProjection> macs) {
        loggingService.observe(LOG_PREFIX, LogLayer.SCHEDULER, UlakLoginProfileSchedulerLogConstant.STEP_STARTING,
                "deliverToEachMac");
        int queued = 0;
        int skipped = 0;
        int failed = 0;
        // The organizations this server refused in this run; their other Macs ask for no token.
        Set<UUID> refusedOrganizations = new HashSet<>();
        // Each Mac is claimed, gets its token and has its profile queued under its own organization.
        for (DeviceLoginProfileTargetProjection mac : macs) {
            try {
                if (refusedOrganizations.contains(mac.getOrganizationId())) {
                    // Claimed without a token request, so this Mac waits one request interval like the refused
                    // one and the next runs reach the Macs behind it.
                    deviceLoginProfileService.claimMac(mac.getOrganizationId(), mac.getDeviceId());
                    skipped++;
                } else {
                    boolean queuedNow = deviceLoginProfileDeliveryService.deliverLoginProfile(
                            mac.getOrganizationId(), mac.getDeviceId());
                    // A Mac another run claimed since it was listed is skipped, so it never gets two tokens.
                    if (queuedNow) {
                        queued++;
                    } else {
                        skipped++;
                    }
                }
            } catch (ApplicationException e) {
                failed++;
                // rule-10-no-op -- reason: the cause was logged as an error where it was thrown, such as a login
                // server that refused this Mac's token; the other Macs must still be served, and a run after the
                // request interval finds this one again.
                loggingService.warn(LOG_PREFIX, LogLayer.SCHEDULER,
                        UlakLoginProfileSchedulerLogConstant.ROLLOUT_REFUSED, mac.getDeviceId(), e.getErrorCode());
                String errorCode = e.getErrorCode();
                // This server may not register the organization's Macs, so the same refusal awaits the others.
                if (ExceptionDomainKeycloakError.UPS_KEYCLOAK_REALM_NOT_SERVED.getCode().equals(errorCode)) {
                    refusedOrganizations.add(mac.getOrganizationId());
                    loggingService.warn(LOG_PREFIX, LogLayer.SCHEDULER,
                            UlakLoginProfileSchedulerLogConstant.ROLLOUT_ORGANIZATION_SKIPPED, mac.getDeviceId());
                }
                // The login server is not set up or fails for everyone, so every later Mac would only wait for the
                // same failure; the Macs not reached stay unclaimed for the next run. A refused token of one Mac
                // (KCK_UPS_005) is not such a failure, so the loop goes on with the next Mac.
                if (ExceptionDomainKeycloakError.UPS_KEYCLOAK_REGISTRAR_NOT_CONFIGURED.getCode().equals(errorCode)
                        || ExceptionDomainKeycloakError.UPS_KEYCLOAK_UNAVAILABLE.getCode().equals(errorCode)) {
                    // rule-10-no-op -- reason: the failure was logged at error where it was thrown; a scheduled job
                    // has no caller to rethrow to, and the next run tries the rest of the batch again.
                    loggingService.warn(LOG_PREFIX, LogLayer.SCHEDULER,
                            UlakLoginProfileSchedulerLogConstant.ROLLOUT_STOPPED, mac.getDeviceId(), errorCode);
                    break;
                }
            } catch (RuntimeException e) {
                failed++;
                // rule-10-no-op -- reason: logged as an error for the alerting on error logs; a scheduled job has
                // no caller to rethrow to, the other Macs must still be served, and a later run finds this one
                // again.
                loggingService.error(LOG_PREFIX, LogLayer.SCHEDULER,
                        UlakLoginProfileSchedulerLogConstant.ROLLOUT_FAILED, e, mac.getDeviceId());
            }
        }
        // The outcome of the run is a business event, so it is logged once at info.
        loggingService.info(LOG_PREFIX, LogLayer.SCHEDULER, UlakLoginProfileSchedulerLogConstant.ROLLOUT_COMPLETED,
                macs.size(), queued, skipped, failed);
        loggingService.observe(LOG_PREFIX, LogLayer.SCHEDULER, UlakLoginProfileSchedulerLogConstant.STEP_FINISHED,
                "deliverToEachMac");
    }

    /**
     * Purpose:
     * Reads one batch of the Macs that accepted the login app and have not listed it since; none when the read
     * fails, which is logged as an error.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-25
     * @return the Macs to ask for their apps; empty when the read failed
     */
    private List<DeviceAppListTargetProjection> findMacsToAskForTheirApps() {
        loggingService.observe(LOG_PREFIX, LogLayer.SCHEDULER, UlakLoginProfileSchedulerLogConstant.STEP_STARTING,
                "findMacsToAskForTheirApps");
        List<DeviceAppListTargetProjection> macs = List.of();
        // A failed read only skips the early question; the profiles of this run must still go out.
        try {
            macs = deviceLoginProfileQueryService.listMacsToAskForTheirApps(
                    DeviceLoginProfileConstant.DELIVERY_BATCH_SIZE);
        } catch (RuntimeException e) {
            // rule-10-no-op -- reason: logged as an error for the alerting on error logs; a scheduled job has no
            // caller to rethrow to, the profiles must still go out, and the next run reads again.
            loggingService.error(LOG_PREFIX, LogLayer.SCHEDULER,
                    UlakLoginProfileSchedulerLogConstant.APP_LISTS_NOT_READ, e);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SCHEDULER, UlakLoginProfileSchedulerLogConstant.STEP_FINISHED,
                "findMacsToAskForTheirApps");
        return macs;
    }

    /**
     * Purpose:
     * Asks each Mac on its own for its inventory, which holds its installed apps, and logs how many commands were
     * queued and how many Macs failed.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-25
     * @param macs the Macs to ask for their apps
     */
    private void askEachMacForItsApps(List<DeviceAppListTargetProjection> macs) {
        loggingService.observe(LOG_PREFIX, LogLayer.SCHEDULER, UlakLoginProfileSchedulerLogConstant.STEP_STARTING,
                "askEachMacForItsApps");
        int commandsQueued = 0;
        int failed = 0;
        // Each Mac is asked under its own organization; a command of a kind still waiting is not queued twice.
        for (DeviceAppListTargetProjection mac : macs) {
            try {
                commandsQueued += deviceInventoryService.queueInventory(mac.getOrganizationId(), mac.getDeviceId());
            } catch (ApplicationException e) {
                failed++;
                // rule-10-no-op -- reason: the cause was logged where it was thrown, such as a Mac deleted or
                // unenrolled since it was listed; the other Macs must still be asked, and a later run finds this
                // one again if it still needs asking.
                loggingService.warn(LOG_PREFIX, LogLayer.SCHEDULER,
                        UlakLoginProfileSchedulerLogConstant.APP_LIST_REFUSED, mac.getDeviceId(), e.getErrorCode());
            } catch (RuntimeException e) {
                failed++;
                // rule-10-no-op -- reason: logged as an error for the alerting on error logs; a scheduled job has
                // no caller to rethrow to, the other Macs must still be asked, and a later run finds this one again.
                loggingService.error(LOG_PREFIX, LogLayer.SCHEDULER,
                        UlakLoginProfileSchedulerLogConstant.APP_LIST_FAILED, e, mac.getDeviceId());
            }
        }
        // The outcome of the early question is logged once at info, next to the rollout's own outcome.
        loggingService.info(LOG_PREFIX, LogLayer.SCHEDULER, UlakLoginProfileSchedulerLogConstant.APP_LISTS_COMPLETED,
                macs.size(), commandsQueued, failed);
        loggingService.observe(LOG_PREFIX, LogLayer.SCHEDULER, UlakLoginProfileSchedulerLogConstant.STEP_FINISHED,
                "askEachMacForItsApps");
    }
}

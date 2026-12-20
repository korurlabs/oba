package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.abm.client.AbmClient;
import com.korur.oba.connect.apple.abm.dto.AbmSession;
import com.korur.oba.connect.apple.abm.dto.AbmSyncState;
import com.korur.oba.connect.apple.abm.dto.api.AbmDevicePageResponse;
import com.korur.oba.connect.apple.abm.dto.api.AbmProfileRequest;
import com.korur.oba.connect.apple.abm.dto.api.AbmProfileResponse;
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.connect.apple.service.AppleConnectionQueryService;
import com.korur.oba.connect.apple.service.AppleConnectionService;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DeviceAbmConstant;
import com.korur.oba.shrine.device.constant.service.DeviceAbmSyncServiceLogConstant;
import com.korur.oba.shrine.device.dto.DeviceAbmEntry;
import com.korur.oba.shrine.device.service.DeviceAbmQueryService;
import com.korur.oba.shrine.device.service.DeviceAbmService;
import com.korur.oba.shrine.device.service.DeviceAbmSyncService;
import com.korur.oba.shrine.device.util.DeviceAbmUtil;

/**
 * Purpose:
 * Runs the Apple Business sync of one connection; see {@link DeviceAbmSyncService}.
 *
 * Bigger picture:
 * Not transactional on purpose: Apple is read between short transactions of the Apple connection and
 * device services, so no row lock and no database connection waits on Apple. The work of one run is
 * bounded by {@link DeviceAbmConstant#MAX_PAGES_PER_RUN} pages and one profile batch; whatever remains
 * continues from the stored cursor in the next run.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Service
@RequiredArgsConstructor
public class DeviceAbmSyncServiceImpl implements DeviceAbmSyncService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceAbmSyncServiceImpl.class);

    private final AppleConnectionQueryService appleConnectionQueryService;
    private final AppleConnectionService appleConnectionService;
    private final DeviceAbmService deviceAbmService;
    private final DeviceAbmQueryService deviceAbmQueryService;
    private final AbmClient abmClient;
    private final Clock clock;
    private final LoggingService loggingService;

    @Override
    public void syncConnection(UUID connectionId) {
        // Record what was asked.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceAbmSyncServiceLogConstant.SYNC_STARTED,
                connectionId);
        // Where the connection's sync stands, with its server token and its organization.
        AbmSyncState state = appleConnectionQueryService.getAbmSyncState(connectionId);
        try {
            // One session serves the whole run.
            AbmSession session = abmClient.openSession(state.serverToken());
            // Store every Mac the device list names since the last run.
            int pagesRead = readDeviceList(session, state);
            // Give one batch of listed Macs without it the enrollment profile.
            int profilesAssigned = assignProfile(session, state);
            // A run that reached its end clears an earlier failure.
            appleConnectionService.recordAbmSyncSucceeded(state.organizationId(), connectionId);
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DeviceAbmSyncServiceLogConstant.SYNC_COMPLETED,
                    connectionId, pagesRead, profilesAssigned);
        } catch (ApplicationException exception) {
            // The failure was logged where it was thrown; the admin sees its code on the connection, and the
            // next run starts from the last stored cursor.
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, DeviceAbmSyncServiceLogConstant.SYNC_FAILED,
                    connectionId, exception.getErrorCode());
            appleConnectionService.recordAbmSyncFailed(state.organizationId(), connectionId,
                    exception.getErrorCode());
        }
    }

    /**
     * Reads pages of the device list until Apple has no more or the run's bound is reached, and stores
     * each page's Macs and then its cursor. Until the first full read is complete the cursor continues that
     * read; afterwards it reads the changes. A cursor Apple no longer accepts is dropped and the full read
     * starts again; the restart counts as a page, so a run never loops. A full read from the beginning
     * stores when it started, so the Macs it did not name can be marked removed once it completes.
     */
    private int readDeviceList(AbmSession session, AbmSyncState state) {
        String cursor = state.deviceCursor();
        boolean devicesFetched = state.devicesFetched();
        Instant fullReadStartedAt = state.fullReadStartedAt();
        if (!devicesFetched && cursor == null) {
            fullReadStartedAt = startFullRead(state);
        }
        boolean moreToRead = true;
        int pagesRead = 0;
        while (moreToRead && pagesRead < DeviceAbmConstant.MAX_PAGES_PER_RUN) {
            pagesRead = pagesRead + 1;
            AbmDevicePageResponse page;
            try {
                if (devicesFetched) {
                    page = abmClient.syncDevices(session, cursor);
                } else {
                    page = abmClient.fetchDevices(session, cursor);
                }
            } catch (ApplicationException exception) {
                boolean cursorExpired = ExceptionDomainAppleError.UPS_APPLE_ABM_CURSOR_EXPIRED.getCode()
                        .equals(exception.getErrorCode());
                // Any other failure, or a refusal of the first page, ends the run.
                if (!cursorExpired || cursor == null) {
                    throw exception;
                }
                loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, DeviceAbmSyncServiceLogConstant.CURSOR_RESTARTED,
                        state.connectionId());
                cursor = null;
                devicesFetched = false;
                fullReadStartedAt = startFullRead(state);
                continue;
            }
            // iPhones, iPads and Apple TVs on the server are not Ulak's; only their count is reported.
            int nonMacDevices = DeviceAbmUtil.countNonMacDevices(page.devices());
            if (nonMacDevices > 0) {
                loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, DeviceAbmSyncServiceLogConstant.NON_MAC_SKIPPED,
                        state.connectionId(), nonMacDevices);
            }
            // Each Mac in its own short transaction, its latest change only.
            List<DeviceAbmEntry> entries = DeviceAbmUtil.buildEntries(page.devices(), clock.instant());
            for (DeviceAbmEntry entry : entries) {
                deviceAbmService.applyAbmEntry(state.organizationId(), entry);
            }
            if (page.cursor() != null) {
                cursor = page.cursor();
            }
            // The last page of a full read completes it; from then on the cursor reads changes. The Macs it
            // did not name are marked removed before the completion is stored, so a stopped run repeats it.
            if (!page.moreToFollow()) {
                if (!devicesFetched) {
                    markUnlistedRemoved(state, fullReadStartedAt);
                }
                devicesFetched = true;
                moreToRead = false;
            }
            // Stored after the page's Macs, so a stopped run reads this page again rather than skip it.
            appleConnectionService.recordAbmDevicePosition(state.organizationId(), state.connectionId(), cursor,
                    devicesFetched);
        }
        return pagesRead;
    }

    /**
     * Drops the cursor and stores the start of a full read from the beginning of the list.
     */
    private Instant startFullRead(AbmSyncState state) {
        Instant startedAt = clock.instant();
        appleConnectionService.recordAbmFullReadStarted(state.organizationId(), state.connectionId(), startedAt);
        return startedAt;
    }

    /**
     * Marks removed the Macs a completed full read did not name, the way a removal in the change list is
     * stored. Only a read whose start is known is trusted: a read that began before the start was stored
     * could have named a Mac without recording it, and that Mac must not be taken for removed.
     */
    private void markUnlistedRemoved(AbmSyncState state, Instant fullReadStartedAt) {
        if (fullReadStartedAt == null) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DeviceAbmSyncServiceLogConstant.UNLISTED_NOT_CHECKED,
                    state.connectionId());
            return;
        }
        List<String> serialNumbers = deviceAbmQueryService.listSerialNumbersNotListedSince(state.organizationId(),
                fullReadStartedAt);
        if (serialNumbers.isEmpty()) {
            return;
        }
        Instant removedAt = clock.instant();
        // Each Mac in its own short transaction under its row lock, as a removal of the change list.
        for (String serialNumber : serialNumbers) {
            DeviceAbmEntry removal = new DeviceAbmEntry(serialNumber, null, removedAt, null, null);
            deviceAbmService.applyAbmEntry(state.organizationId(), removal);
        }
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DeviceAbmSyncServiceLogConstant.UNLISTED_MARKED_REMOVED,
                state.connectionId(), serialNumbers.size());
    }

    /**
     * Assigns the enrollment profile to one batch of listed Macs without it. The first batch of a
     * connection defines the profile at Apple with those Macs, which assigns it in the same call, and the
     * profile is stored for later batches. Each Mac's outcome is stored on its device: a Mac Apple refused
     * shows the error code and is tried again in a later run, after the Macs that never failed.
     */
    private int assignProfile(AbmSession session, AbmSyncState state) {
        List<String> serialNumbers = deviceAbmQueryService.listSerialNumbersAwaitingProfile(state.organizationId(),
                state.profileUuid(), DeviceAbmConstant.PROFILE_BATCH_SIZE);
        if (serialNumbers.isEmpty()) {
            return 0;
        }
        String profileUuid = state.profileUuid();
        AbmProfileResponse answer;
        if (profileUuid == null) {
            AbmProfileRequest profile = appleConnectionQueryService.buildAbmEnrollmentProfile(state.connectionId(),
                    serialNumbers);
            answer = abmClient.defineProfile(session, profile);
            profileUuid = answer.profileUuid();
            appleConnectionService.recordAbmProfile(state.organizationId(), state.connectionId(), profileUuid);
        } else {
            answer = abmClient.assignProfile(session, profileUuid, serialNumbers);
        }
        int assigned = 0;
        for (String serialNumber : serialNumbers) {
            String outcome = null;
            if (answer.devices() != null) {
                outcome = answer.devices().get(serialNumber);
            }
            if (DeviceAbmConstant.PROFILE_OUTCOME_SUCCESS.equals(outcome)) {
                deviceAbmService.recordProfileOutcome(state.organizationId(), serialNumber, profileUuid, null);
                assigned = assigned + 1;
            } else {
                deviceAbmService.recordProfileOutcome(state.organizationId(), serialNumber, profileUuid,
                        ExceptionDomainAppleError.UPS_APPLE_ABM_PROFILE_NOT_ASSIGNED.getCode());
            }
        }
        if (assigned < serialNumbers.size()) {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, DeviceAbmSyncServiceLogConstant.PROFILE_NOT_ASSIGNED,
                    state.connectionId(), serialNumbers.size() - assigned, serialNumbers.size());
        }
        return assigned;
    }
}

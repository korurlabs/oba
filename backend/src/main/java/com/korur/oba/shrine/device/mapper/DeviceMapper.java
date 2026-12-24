package com.korur.oba.shrine.device.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDeviceFindingInternal;
import com.korur.oba.apps.kazan.compliance.service.ComplianceDeviceFindingQueryService;
import com.korur.oba.apps.kazan.compliance.util.ComplianceDeviceVersionUtil;
import com.korur.oba.connect.apple.helper.AppleMdmPlistHelper;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DeviceConstant;
import com.korur.oba.shrine.device.constant.DeviceInventoryConstant;
import com.korur.oba.shrine.device.constant.DevicePostureConstant;
import com.korur.oba.shrine.device.constant.DeviceUpdateDeclarationConstant;
import com.korur.oba.shrine.device.constant.service.DeviceFindingQueryServiceLogConstant;
import com.korur.oba.shrine.device.constant.service.DevicePostureQueryServiceLogConstant;
import com.korur.oba.shrine.device.constant.service.DeviceServiceLogConstant;
import com.korur.oba.shrine.device.dto.DeviceAssetEntry;
import com.korur.oba.shrine.device.dto.DeviceBaselineEntry;
import com.korur.oba.shrine.device.dto.DeviceErrorChainEntry;
import com.korur.oba.shrine.device.dto.DeviceInstalledAppEntry;
import com.korur.oba.shrine.device.dto.DevicePostureEntry;
import com.korur.oba.shrine.device.dto.DevicePostureVerdict;
import com.korur.oba.shrine.device.dto.response.DeviceCommandResponse;
import com.korur.oba.shrine.device.dto.response.DeviceComplianceResponse;
import com.korur.oba.shrine.device.dto.response.DeviceDetailResponse;
import com.korur.oba.shrine.device.dto.response.DeviceInstalledAppResponse;
import com.korur.oba.shrine.device.dto.response.DeviceListResponse;
import com.korur.oba.shrine.device.dto.response.DeviceOwnerResponse;
import com.korur.oba.shrine.device.dto.response.DevicePostureCheckResponse;
import com.korur.oba.shrine.device.dto.response.DevicePostureCheckResponse.DevicePostureScoreResponse;
import com.korur.oba.shrine.device.dto.response.embedded.DeviceCommandErrorEmbeddedResponse;
import com.korur.oba.shrine.device.dto.response.embedded.DeviceEnrollmentEmbeddedResponse;
import com.korur.oba.shrine.device.dto.response.embedded.DeviceFindingEmbeddedResponse;
import com.korur.oba.shrine.device.dto.response.embedded.DeviceOwnerEmbeddedResponse;
import com.korur.oba.shrine.device.dto.response.embedded.DeviceSecurityEmbeddedResponse;
import com.korur.oba.shrine.device.dto.response.embedded.DeviceUpdateEmbeddedResponse;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceCommand;
import com.korur.oba.shrine.device.entity.DeviceDeclaration;
import com.korur.oba.shrine.device.entity.DeviceEnrollment;
import com.korur.oba.shrine.device.entity.DeviceInstalledApp;
import com.korur.oba.shrine.device.entity.DeviceInventory;
import com.korur.oba.shrine.device.enums.DeviceInventoryKind;
import com.korur.oba.shrine.device.helper.DeviceHelper;
import com.korur.oba.shrine.device.service.DeviceBaselineQueryService;
import com.korur.oba.shrine.device.service.DeviceDeclarationQueryService;
import com.korur.oba.shrine.device.service.DeviceEnrollmentQueryService;
import com.korur.oba.shrine.device.service.DeviceFileVaultKeyQueryService;
import com.korur.oba.shrine.device.service.DeviceInventoryQueryService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;
import com.korur.oba.shrine.identity.service.UserQueryService;

/**
 * Builds the responses and audit values of a managed Mac. Owners are read through
 * {@link UserQueryService} in one lookup per call, inside the caller's transaction, so they match the
 * devices and a page of the list costs one query for its owners however many it shows. It also builds the answer to
 * Cloudflare's posture check from the verdict on each device.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-24
 */
@Component
@RequiredArgsConstructor
public class DeviceMapper {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceMapper.class);

    private final UserQueryService userQueryService;
    private final DeviceEnrollmentQueryService deviceEnrollmentQueryService;
    private final DeviceInventoryQueryService deviceInventoryQueryService;
    private final DeviceFileVaultKeyQueryService deviceFileVaultKeyQueryService;
    private final DeviceBaselineQueryService deviceBaselineQueryService;
    private final DeviceDeclarationQueryService deviceDeclarationQueryService;
    private final AppleMdmPlistHelper appleMdmPlistHelper;
    private final DeviceHelper deviceHelper;
    private final ComplianceDeviceFindingQueryService complianceDeviceFindingQueryService;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Maps a page of devices to the rows of the device list, in the given order.
     *
     * Bigger picture:
     * An owner whose user no longer exists keeps the id without names, so the admin sees an owner is set. Each
     * row flags an encrypted Mac whose recovery key Ulak does not hold, so the admin sees it without opening it,
     * and carries the Mac's software update state beside the version and day the organization requires. The
     * owners, the SecurityInfo answers, the update reports, the escrowed keys and the update enforcement of the
     * page are each read in one lookup, so a page costs the same number of queries however many Macs it shows.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-24
     * @param devices the Macs on the page, in the order to keep
     * @return one row per Mac, in the same order
     */
    public List<DeviceListResponse> toListResponses(List<Device> devices) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceServiceLogConstant.MAPPING_LIST, devices.size());

        // The assigned owners of every Mac on the page, read in one lookup
        Set<UUID> ownerUserIds = selectOwnerUserIds(devices);
        Map<UUID, DeviceOwnerEmbeddedResponse> ownersById = buildPeopleById(ownerUserIds);

        // The security and update state each Mac on the page last reported and the Macs whose key counts,
        // one lookup each
        List<UUID> macsOnThePage = selectDeviceIds(devices);
        Map<UUID, DeviceInventory> securityInfoForEachMac = findInventoryForEachMac(devices, macsOnThePage,
                DeviceInventoryKind.SECURITY_INFO);
        Map<UUID, DeviceInventory> updateReportForEachMac = findInventoryForEachMac(devices, macsOnThePage,
                DeviceInventoryKind.SOFTWARE_UPDATE);
        Set<UUID> macsWithEscrowedKey = findMacsWithUsableKey(devices, macsOnThePage);

        // The update the organization requires of every Mac, read once for the page
        Optional<DeviceDeclaration> updateEnforcement = findUpdateEnforcement(devices);

        // Each Mac's update state beside the version and day the organization requires
        Map<UUID, DeviceUpdateEmbeddedResponse> updateStateForEachMac = buildUpdateStateForEachMac(devices,
                updateReportForEachMac, updateEnforcement);

        // One row per Mac with its owner, whether its disk is encrypted without an escrowed key and its updates
        List<DeviceListResponse> rows = buildListRows(devices, ownersById, securityInfoForEachMac,
                macsWithEscrowedKey, updateStateForEachMac);

        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceServiceLogConstant.LIST_MAPPED, rows.size(),
                ownersById.size());
        return rows;
    }

    /**
     * Purpose:
     * Builds the entries another domain reads about the organization's enrolled Macs.
     *
     * Bigger picture:
     * Only the serial, name, model and owner id leave the device domain; no owner is looked up, since
     * the reader keeps the id.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param devices the Macs, in the order to keep
     * @return one entry per Mac, in the same order
     */
    public List<DeviceAssetEntry> toAssetEntries(List<Device> devices) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceServiceLogConstant.MAPPING_ASSET_ENTRIES,
                devices.size());
        List<DeviceAssetEntry> entries = new ArrayList<>();
        // One entry per Mac, field by field.
        for (Device device : devices) {
            entries.add(new DeviceAssetEntry(device.getSerialNumber(), device.getName(), device.getModel(),
                    device.getOwnerUserId()));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceServiceLogConstant.ASSET_ENTRIES_MAPPED,
                entries.size());
        return entries;
    }

    /**
     * Purpose:
     * Builds the entries the device rules read about the organization's enrolled Macs.
     *
     * Bigger picture:
     * Only a protection value the Mac reported as a boolean is kept; a missing or malformed one stays null, so the
     * rule that reads it answers UNKNOWN. Gatekeeper and the installed profiles are not recorded yet and stay null.
     * The SecurityInfo answers and the escrowed keys of all the Macs are each read in one lookup, so checking
     * every Mac costs the same number of reads however many Macs there are.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-24
     * @param devices the Macs, in the order to keep
     * @return one entry per Mac, in the same order
     */
    public List<DevicePostureEntry> toPostureEntries(List<Device> devices) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceServiceLogConstant.MAPPING_POSTURE_ENTRIES,
                devices.size());

        // The security state each Mac last reported and the Macs whose key counts, one lookup each
        List<UUID> macsToCheck = selectDeviceIds(devices);
        Map<UUID, DeviceInventory> securityInfoForEachMac = findInventoryForEachMac(devices, macsToCheck,
                DeviceInventoryKind.SECURITY_INFO);
        Set<UUID> macsWithEscrowedKey = findMacsWithUsableKey(devices, macsToCheck);

        // One entry per Mac with the protection switches it reported; a Mac that reported none keeps them null
        List<DevicePostureEntry> entries = buildPostureEntries(devices, securityInfoForEachMac, macsWithEscrowedKey);

        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceServiceLogConstant.POSTURE_ENTRIES_MAPPED,
                entries.size());
        return entries;
    }

    /**
     * Maps a device to who uses it: the assigned owner and the owner the Mac reports. An owner whose user
     * no longer exists keeps the id without names, so the admin sees an owner is set.
     */
    public DeviceOwnerResponse toOwnerResponse(Device device) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceServiceLogConstant.MAPPING_OWNER, device.getId());

        // The person an admin assigned, with the names their profile holds
        Set<UUID> ownerUserIds = selectOwnerUserIds(List.of(device));
        DeviceOwnerEmbeddedResponse owner = buildPeopleById(ownerUserIds).get(device.getOwnerUserId());

        DeviceOwnerResponse response = DeviceOwnerResponse.builder()
                .deviceId(device.getId())
                .serialNumber(device.getSerialNumber())
                .owner(owner)
                .suggestedOwnerEmail(device.getSuggestedOwnerEmail())
                .build();

        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceServiceLogConstant.OWNER_MAPPED, device.getId(),
                owner != null);
        return response;
    }

    /**
     * Purpose:
     * Maps a device to its device page: what the Mac reports, who uses it, the identity it answers under
     * now, its last reported security state, whether its macOS is below the organization's minimum,
     * whether its disk is encrypted while Ulak holds no recovery key for it, and its software update state
     * beside the version and day the organization requires.
     *
     * Bigger picture:
     * The enrollment's push and bootstrap secrets are left out, and so is the recovery key: only whether
     * Ulak holds one that counts is read.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-24
     * @param device the device
     * @return the device page
     */
    public DeviceDetailResponse toDetailResponse(Device device) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceServiceLogConstant.MAPPING_DETAIL, device.getId());

        // The person an admin assigned, with the names their profile holds
        Set<UUID> ownerUserIds = selectOwnerUserIds(List.of(device));
        DeviceOwnerEmbeddedResponse owner = buildPeopleById(ownerUserIds).get(device.getOwnerUserId());

        // The identity the Mac answers under now, without its secrets; none while it is not enrolled
        Optional<DeviceEnrollment> activeEnrollment = deviceEnrollmentQueryService.findActiveEnrollment(
                device.getOrganizationId(), device.getId());
        DeviceEnrollmentEmbeddedResponse enrollment = buildEnrollment(activeEnrollment);

        // The security state of the Mac's last SecurityInfo answer; none before its first
        Optional<DeviceInventory> securityInventory = deviceInventoryQueryService.findInventory(
                device.getOrganizationId(), device.getId(), DeviceInventoryKind.SECURITY_INFO);
        DeviceSecurityEmbeddedResponse security = buildSecurity(securityInventory);

        // The same minimum version Kazan's device rule judges the Mac against
        DeviceBaselineEntry baseline = deviceBaselineQueryService.getEffectiveBaseline(device.getOrganizationId());
        Boolean belowMinimumMacos = isBelowMinimumMacos(device.getOsVersion(), baseline.minimumMacosVersion());

        // An encrypted disk whose recovery key Ulak does not hold, as on a Mac encrypted before enrollment
        boolean recoveryKeyEscrowed = deviceFileVaultKeyQueryService.findDevicesWithUsableKey(
                device.getOrganizationId(), List.of(device.getId())).contains(device.getId());
        Boolean fileVaultKeyMissing = deviceHelper.isFileVaultKeyMissing(securityInventory.orElse(null),
                recoveryKeyEscrowed);

        // The Mac's last update report and the update the organization requires of it, while its Macs apply it
        Map<UUID, DeviceInventory> updateReportForThisMac = deviceInventoryQueryService.findInventories(
                device.getOrganizationId(), List.of(device.getId()), DeviceInventoryKind.SOFTWARE_UPDATE);
        Optional<DeviceDeclaration> updateEnforcement = deviceDeclarationQueryService.findAppliedUpdateEnforcement(
                device.getOrganizationId());
        DeviceUpdateEmbeddedResponse update = buildUpdateStateForEachMac(List.of(device), updateReportForThisMac,
                updateEnforcement).get(device.getId());

        DeviceDetailResponse response = DeviceDetailResponse.builder()
                .id(device.getId())
                .serialNumber(device.getSerialNumber())
                .udid(device.getUdid())
                .name(device.getName())
                .model(device.getModel())
                .osVersion(device.getOsVersion())
                .osBuild(device.getOsBuild())
                .owner(owner)
                .suggestedOwnerEmail(device.getSuggestedOwnerEmail())
                .status(device.getStatus())
                .lastCheckInAt(device.getLastCheckInAt())
                .createdAt(device.getCreatedAt())
                .activeEnrollment(enrollment)
                .security(security)
                .belowMinimumMacos(belowMinimumMacos)
                .fileVaultKeyMissing(fileVaultKeyMissing)
                .update(update)
                .build();

        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceServiceLogConstant.DETAIL_MAPPED, device.getId(),
                enrollment != null);
        return response;
    }

    /**
     * Maps a page of a Mac's commands to the rows of its command history, in the given order. A requester
     * whose user no longer exists keeps the id without names.
     */
    public List<DeviceCommandResponse> toCommandResponses(List<DeviceCommand> commands) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceServiceLogConstant.MAPPING_COMMANDS,
                commands.size());

        // The people who asked for the commands on the page, read in one lookup
        Set<UUID> requesterUserIds = selectRequesterUserIds(commands);
        Map<UUID, DeviceOwnerEmbeddedResponse> requestersById = buildPeopleById(requesterUserIds);

        // The domain and code of each error the Mac reported, per command; its own descriptions stay stored
        Map<UUID, List<DeviceCommandErrorEmbeddedResponse>> reportedErrorsPerCommand =
                buildReportedErrorsPerCommand(commands);

        // One row per command with its requester and error codes, without payload, result, PIN or ErrorChain
        List<DeviceCommandResponse> rows = buildCommandRows(commands, requestersById, reportedErrorsPerCommand);

        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceServiceLogConstant.COMMANDS_MAPPED, rows.size(),
                requestersById.size());
        return rows;
    }

    /**
     * The facts an owner change records in the audit trail: the Mac's serial and its owner. The reported
     * email is left out: it is the Mac's claim, not the admin's decision the row records.
     */
    public Map<String, Object> toOwnerAuditValues(Device device) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put(DeviceConstant.AUDIT_FIELD_SERIAL_NUMBER, device.getSerialNumber());
        values.put(DeviceConstant.AUDIT_FIELD_OWNER_USER_ID, device.getOwnerUserId());
        return values;
    }

    /**
     * Maps a page of a Mac's installed apps to their rows, in the given order.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-22
     */
    public List<DeviceInstalledAppResponse> toInstalledAppResponses(List<DeviceInstalledApp> apps) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceServiceLogConstant.MAPPING_INSTALLED_APPS,
                apps.size());

        // One row per app with what the Mac reported and when it was read
        List<DeviceInstalledAppResponse> rows = buildInstalledAppRows(apps);

        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceServiceLogConstant.INSTALLED_APPS_MAPPED,
                rows.size());
        return rows;
    }

    /**
     * Purpose:
     * Maps the installed apps of the organization's Macs to the entries the compliance domain reads, field by field.
     *
     * Bigger picture:
     * Only the Mac, the bundle id and the version leave the device domain, which is all a CVE match needs.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param apps the stored apps, in the order to keep
     * @return one entry per app, in the same order
     */
    public List<DeviceInstalledAppEntry> toInstalledAppEntries(List<DeviceInstalledApp> apps) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceServiceLogConstant.MAPPING_INSTALLED_APP_ENTRIES,
                apps.size());
        // One entry per app with the Mac that listed it and its version
        List<DeviceInstalledAppEntry> entries = buildInstalledAppEntries(apps);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceServiceLogConstant.INSTALLED_APP_ENTRIES_MAPPED,
                entries.size());
        return entries;
    }

    /**
     * Reads the answer of the given kind of each device that has one, by device ID, in one lookup. The devices
     * of one call all belong to the organization that asked, so the first one names it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     */
    private Map<UUID, DeviceInventory> findInventoryForEachMac(List<Device> devices, List<UUID> deviceIds,
            DeviceInventoryKind kind) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceServiceLogConstant.STEP_STARTING,
                "findInventoryForEachMac");
        Map<UUID, DeviceInventory> answerForEachMac = new HashMap<>();
        // No Macs have no answers to read.
        if (!devices.isEmpty()) {
            answerForEachMac = deviceInventoryQueryService.findInventories(devices.get(0).getOrganizationId(),
                    deviceIds, kind);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceServiceLogConstant.STEP_FINISHED,
                "findInventoryForEachMac");
        return answerForEachMac;
    }

    /**
     * Reads the organization's update enforcement its Macs apply, once per call; empty for no devices, when the
     * organization has none or when its activation no longer names it. The devices of one call all belong to the
     * organization that asked, so the first one names it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     */
    private Optional<DeviceDeclaration> findUpdateEnforcement(List<Device> devices) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceServiceLogConstant.STEP_STARTING,
                "findUpdateEnforcement");
        Optional<DeviceDeclaration> updateEnforcement = Optional.empty();
        // No Macs need no enforcement read.
        if (!devices.isEmpty()) {
            updateEnforcement = deviceDeclarationQueryService.findAppliedUpdateEnforcement(
                    devices.get(0).getOrganizationId());
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceServiceLogConstant.STEP_FINISHED,
                "findUpdateEnforcement");
        return updateEnforcement;
    }

    /**
     * Builds the update state of each device, by device ID: what its last update report said beside the version
     * and day the organization's enforcement requires. A device with no report while the organization has no
     * enforcement has nothing to show and gets no entry. A reported value counts only as text, so a malformed
     * one reads as not reported.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     */
    private Map<UUID, DeviceUpdateEmbeddedResponse> buildUpdateStateForEachMac(List<Device> devices,
            Map<UUID, DeviceInventory> updateReportForEachMac, Optional<DeviceDeclaration> updateEnforcement) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceServiceLogConstant.STEP_STARTING,
                "buildUpdateStateForEachMac");
        String targetVersion = null;
        LocalDate deadlineDay = null;
        // The enforcement names one version and one deadline for every Mac of the organization.
        if (updateEnforcement.isPresent()) {
            Map<String, Object> enforcement = updateEnforcement.get().getPayload();
            if (enforcement.get(DeviceUpdateDeclarationConstant.KEY_TARGET_OS_VERSION) instanceof String version) {
                targetVersion = version;
            }
            // The deadline is a time on the Mac's own clock without a zone, so only its day is shown, the same
            // day for every viewer.
            if (enforcement.get(DeviceUpdateDeclarationConstant.KEY_TARGET_LOCAL_DATE_TIME) instanceof String due) {
                deadlineDay = LocalDateTime.parse(due, DeviceUpdateDeclarationConstant.TARGET_LOCAL_DATE_TIME_FORMAT)
                        .toLocalDate();
            }
        }
        Map<UUID, DeviceUpdateEmbeddedResponse> updateStateForEachMac = new HashMap<>();
        // One state per Mac that reported an update or that the organization requires one of.
        for (Device device : devices) {
            DeviceInventory updateReport = updateReportForEachMac.get(device.getId());
            // Without a report and without an enforcement there is nothing to show.
            if (updateReport == null && updateEnforcement.isEmpty()) {
                continue;
            }
            DeviceUpdateEmbeddedResponse.DeviceUpdateEmbeddedResponseBuilder updateState =
                    DeviceUpdateEmbeddedResponse.builder().targetVersion(targetVersion).deadlineDay(deadlineDay);
            // Only a Mac that reported its update state has an install state, a pending version and a read time.
            if (updateReport != null) {
                Map<String, Object> reported = updateReport.getData();
                if (reported.get(DeviceUpdateDeclarationConstant.STATUS_ITEM_INSTALL_STATE) instanceof String state) {
                    updateState.installState(state);
                }
                if (reported.get(DeviceUpdateDeclarationConstant.STATUS_ITEM_PENDING_OS_VERSION)
                        instanceof String pending) {
                    updateState.pendingVersion(pending);
                }
                updateState.collectedAt(updateReport.getCollectedAt());
            }
            updateStateForEachMac.put(device.getId(), updateState.build());
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceServiceLogConstant.STEP_FINISHED,
                "buildUpdateStateForEachMac");
        return updateStateForEachMac;
    }

    /**
     * Reads which devices have a recovery key that counts, in one lookup. The devices of one call all belong to
     * the organization that asked, so the first one names it.
     */
    private Set<UUID> findMacsWithUsableKey(List<Device> devices, List<UUID> deviceIds) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceServiceLogConstant.STEP_STARTING,
                "findMacsWithUsableKey");
        Set<UUID> macsWithUsableKey = new HashSet<>();
        // No Macs have no keys to read.
        if (!devices.isEmpty()) {
            macsWithUsableKey = deviceFileVaultKeyQueryService.findDevicesWithUsableKey(
                    devices.get(0).getOrganizationId(), deviceIds);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceServiceLogConstant.STEP_FINISHED,
                "findMacsWithUsableKey");
        return macsWithUsableKey;
    }

    /** Selects the ID of each device, in the order the devices come. */
    private List<UUID> selectDeviceIds(List<Device> devices) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceServiceLogConstant.STEP_STARTING,
                "selectDeviceIds");
        List<UUID> deviceIds = new ArrayList<>();
        for (Device device : devices) {
            deviceIds.add(device.getId());
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceServiceLogConstant.STEP_FINISHED,
                "selectDeviceIds");
        return deviceIds;
    }

    /** Selects the assigned owner of each device, once each, in the order the devices come. */
    private Set<UUID> selectOwnerUserIds(List<Device> devices) {
        Set<UUID> ownerUserIds = new LinkedHashSet<>();
        for (Device device : devices) {
            if (device.getOwnerUserId() != null) {
                ownerUserIds.add(device.getOwnerUserId());
            }
        }
        return ownerUserIds;
    }

    /** Selects who asked for each command, once each, leaving out the commands Ulak queued on its own. */
    private Set<UUID> selectRequesterUserIds(List<DeviceCommand> commands) {
        Set<UUID> requesterUserIds = new LinkedHashSet<>();
        for (DeviceCommand command : commands) {
            if (command.getRequestedByUserId() != null) {
                requesterUserIds.add(command.getRequestedByUserId());
            }
        }
        return requesterUserIds;
    }

    /**
     * Purpose:
     * Builds one entry per app, field by field, in the given order.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param apps the stored apps
     * @return one entry per app
     */
    private List<DeviceInstalledAppEntry> buildInstalledAppEntries(List<DeviceInstalledApp> apps) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceServiceLogConstant.STEP_STARTING,
                "buildInstalledAppEntries");
        List<DeviceInstalledAppEntry> entries = new ArrayList<>();
        // Copy the Mac, the bundle id and the version of each app into its entry
        for (DeviceInstalledApp app : apps) {
            entries.add(new DeviceInstalledAppEntry(app.getDeviceId(), app.getBundleId(), app.getVersion()));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceServiceLogConstant.STEP_FINISHED,
                "buildInstalledAppEntries");
        return entries;
    }

    /**
     * Builds one row per installed app, in the order the apps come.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-22
     */
    private List<DeviceInstalledAppResponse> buildInstalledAppRows(List<DeviceInstalledApp> apps) {
        List<DeviceInstalledAppResponse> rows = new ArrayList<>();
        // Copy what the Mac reported for each app and when it was read into its row
        for (DeviceInstalledApp app : apps) {
            rows.add(DeviceInstalledAppResponse.builder()
                    .id(app.getId())
                    .bundleId(app.getBundleId())
                    .name(app.getName())
                    .version(app.getVersion())
                    .collectedAt(app.getCollectedAt())
                    .build());
        }
        return rows;
    }

    /**
     * Builds each person by user id, with one user lookup for all of them, or none when there is nobody.
     * A person whose user no longer exists keeps the id without names.
     */
    private Map<UUID, DeviceOwnerEmbeddedResponse> buildPeopleById(Set<UUID> userIds) {
        Map<UUID, DeviceOwnerEmbeddedResponse> peopleById = new HashMap<>();
        if (userIds.isEmpty()) {
            return peopleById;
        }
        Map<UUID, User> usersById = new HashMap<>();
        for (User user : userQueryService.getUserEntitiesByIds(new ArrayList<>(userIds))) {
            usersById.put(user.getId(), user);
        }
        for (UUID userId : userIds) {
            DeviceOwnerEmbeddedResponse.DeviceOwnerEmbeddedResponseBuilder person =
                    DeviceOwnerEmbeddedResponse.builder().id(userId);
            User user = usersById.get(userId);
            if (user != null) {
                person.email(user.getEmail());
                UserProfile profile = user.getProfile();
                if (profile != null) {
                    person.firstName(profile.getFirstName());
                    person.lastName(profile.getLastName());
                }
            }
            peopleById.put(userId, person.build());
        }
        return peopleById;
    }

    /** Builds the active identity of the Mac without its push and bootstrap secrets; null when none. */
    private DeviceEnrollmentEmbeddedResponse buildEnrollment(Optional<DeviceEnrollment> activeEnrollment) {
        if (activeEnrollment.isEmpty()) {
            return null;
        }
        DeviceEnrollment enrollment = activeEnrollment.get();
        return DeviceEnrollmentEmbeddedResponse.builder()
                .id(enrollment.getId())
                .enrolledAt(enrollment.getEnrolledAt())
                .certificateNotAfter(enrollment.getIdentityCertificateNotAfter())
                .awaitingConfiguration(enrollment.isAwaitingConfiguration())
                .build();
    }

    /**
     * Builds the security state of the Mac's SecurityInfo inventory; null when it has not answered yet.
     */
    private DeviceSecurityEmbeddedResponse buildSecurity(Optional<DeviceInventory> securityInventory) {
        if (securityInventory.isEmpty()) {
            return null;
        }
        DeviceInventory inventory = securityInventory.get();
        Map<String, Object> data = inventory.getData();
        // The inventory also keeps numbers and short text for a field, so a value that is no boolean reads
        // as unknown rather than as off.
        Boolean fileVaultEnabled = null;
        if (data.get(DeviceInventoryConstant.FIELD_FILEVAULT_ENABLED) instanceof Boolean flag) {
            fileVaultEnabled = flag;
        }
        Boolean firewallEnabled = null;
        if (data.get(DeviceInventoryConstant.FIELD_FIREWALL_ENABLED) instanceof Boolean flag) {
            firewallEnabled = flag;
        }
        Boolean systemIntegrityProtectionEnabled = null;
        if (data.get(DeviceInventoryConstant.FIELD_SYSTEM_INTEGRITY_PROTECTION_ENABLED) instanceof Boolean flag) {
            systemIntegrityProtectionEnabled = flag;
        }
        return DeviceSecurityEmbeddedResponse.builder()
                .fileVaultEnabled(fileVaultEnabled)
                .firewallEnabled(firewallEnabled)
                .systemIntegrityProtectionEnabled(systemIntegrityProtectionEnabled)
                .collectedAt(inventory.getCollectedAt())
                .build();
    }

    /**
     * Tells whether the Mac's macOS is below the minimum version; null when either version is missing or
     * in a shape that cannot be compared number by number, so an unknown version is never flagged.
     */
    private Boolean isBelowMinimumMacos(String osVersion, String minimumMacosVersion) {
        Integer comparison = ComplianceDeviceVersionUtil.compareVersions(osVersion, minimumMacosVersion);
        if (comparison == null) {
            return null;
        }
        return comparison < 0;
    }

    /**
     * Builds, per command id, the domain and code of each error the Mac reported; an empty list for a command
     * without errors. The descriptions in the ErrorChain are the Mac's own text and stay stored.
     */
    private Map<UUID, List<DeviceCommandErrorEmbeddedResponse>> buildReportedErrorsPerCommand(
            List<DeviceCommand> commands) {
        Map<UUID, List<DeviceCommandErrorEmbeddedResponse>> reportedErrorsPerCommand = new HashMap<>();
        // Every command gets a list, so each history row carries one even when the Mac reported no error.
        for (DeviceCommand command : commands) {
            List<DeviceCommandErrorEmbeddedResponse> errorCodes = new ArrayList<>();
            // Only a command the Mac answered with an error has an ErrorChain to read.
            if (command.getErrorChain() != null) {
                for (DeviceErrorChainEntry entry : appleMdmPlistHelper.readErrorChain(command.getErrorChain())) {
                    errorCodes.add(DeviceCommandErrorEmbeddedResponse.builder()
                            .errorDomain(entry.domain())
                            .errorCode(entry.code())
                            .build());
                }
            }
            reportedErrorsPerCommand.put(command.getId(), errorCodes);
        }
        return reportedErrorsPerCommand;
    }

    /**
     * Builds one history row per command, in the given order, with the domain and code of each error the
     * Mac reported; the rest of the ErrorChain stays stored.
     */
    private List<DeviceCommandResponse> buildCommandRows(List<DeviceCommand> commands,
                                                         Map<UUID, DeviceOwnerEmbeddedResponse> requestersById,
                                                         Map<UUID, List<DeviceCommandErrorEmbeddedResponse>>
                                                                 reportedErrorsPerCommand) {
        List<DeviceCommandResponse> rows = new ArrayList<>();
        for (DeviceCommand command : commands) {
            rows.add(DeviceCommandResponse.builder()
                    .id(command.getId())
                    .requestType(command.getRequestType())
                    .status(command.getStatus())
                    .requestedBy(requestersById.get(command.getRequestedByUserId()))
                    .createdAt(command.getCreatedAt())
                    .sentAt(command.getSentAt())
                    .completedAt(command.getCompletedAt())
                    .errorReported(command.getErrorChain() != null)
                    .errorCodes(reportedErrorsPerCommand.get(command.getId()))
                    .build());
        }
        return rows;
    }

    /**
     * Builds one list row per device, in the given order, with the owner and the update state already built
     * for it and whether its disk is encrypted while Ulak holds no recovery key for it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-24
     */
    private List<DeviceListResponse> buildListRows(List<Device> devices,
                                                   Map<UUID, DeviceOwnerEmbeddedResponse> ownersById,
                                                   Map<UUID, DeviceInventory> securityInfoForEachMac,
                                                   Set<UUID> macsWithEscrowedKey,
                                                   Map<UUID, DeviceUpdateEmbeddedResponse> updateStateForEachMac) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceServiceLogConstant.STEP_STARTING,
                "buildListRows");
        List<DeviceListResponse> rows = new ArrayList<>();
        // One row per Mac, with the FileVault state it last reported judged against the keys Ulak holds
        for (Device device : devices) {
            rows.add(DeviceListResponse.builder()
                    .id(device.getId())
                    .serialNumber(device.getSerialNumber())
                    .name(device.getName())
                    .model(device.getModel())
                    .osVersion(device.getOsVersion())
                    .owner(ownersById.get(device.getOwnerUserId()))
                    .suggestedOwnerEmail(device.getSuggestedOwnerEmail())
                    .status(device.getStatus())
                    .lastCheckInAt(device.getLastCheckInAt())
                    .fileVaultKeyMissing(deviceHelper.isFileVaultKeyMissing(
                            securityInfoForEachMac.get(device.getId()), macsWithEscrowedKey.contains(device.getId())))
                    .update(updateStateForEachMac.get(device.getId()))
                    .build());
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceServiceLogConstant.STEP_FINISHED,
                "buildListRows");
        return rows;
    }

    /**
     * Builds one posture entry per device, in the given order. A protection switch is kept only when the Mac
     * reported it as a boolean; a Mac without a SecurityInfo answer, and a malformed value, leave it null.
     * Whether Ulak holds the current recovery key is known for every Mac, so it is never null.
     */
    private List<DevicePostureEntry> buildPostureEntries(List<Device> devices,
                                                         Map<UUID, DeviceInventory> securityInfoForEachMac,
                                                         Set<UUID> macsWithEscrowedKey) {
        List<DevicePostureEntry> entries = new ArrayList<>();
        for (Device device : devices) {
            Boolean fileVaultEnabled = null;
            Boolean firewallEnabled = null;
            Boolean systemIntegrityProtectionEnabled = null;
            DeviceInventory securityInfo = securityInfoForEachMac.get(device.getId());
            // Only a Mac that answered SecurityInfo has reported its protection switches
            if (securityInfo != null) {
                Map<String, Object> securityFields = securityInfo.getData();
                // Each switch counts only when the Mac reported it as a boolean
                if (securityFields.get(DeviceInventoryConstant.FIELD_FILEVAULT_ENABLED) instanceof Boolean on) {
                    fileVaultEnabled = on;
                }
                if (securityFields.get(DeviceInventoryConstant.FIELD_FIREWALL_ENABLED) instanceof Boolean on) {
                    firewallEnabled = on;
                }
                if (securityFields.get(DeviceInventoryConstant.FIELD_SYSTEM_INTEGRITY_PROTECTION_ENABLED)
                        instanceof Boolean on) {
                    systemIntegrityProtectionEnabled = on;
                }
            }
            entries.add(new DevicePostureEntry(device.getId(), device.getSerialNumber(),
                    device.getOsVersion(), device.getLastCheckInAt(), fileVaultEnabled, firewallEnabled,
                    systemIntegrityProtectionEnabled, null, null, macsWithEscrowedKey.contains(device.getId())));
        }
        return entries;
    }

    /**
     * Purpose:
     * Maps a Mac to its compliance: the open findings Kazan holds for it and how many there are.
     *
     * Bigger picture:
     * Kazan knows a Mac by its serial number and keeps each failed device rule as an open ticket, so the findings
     * are read through {@link ComplianceDeviceFindingQueryService}, oldest first, with what the page needs to link
     * to each ticket.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param device the Mac, of the organization that asked
     * @return the compliance of the Mac
     */
    public DeviceComplianceResponse toComplianceResponse(Device device) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceFindingQueryServiceLogConstant.MAPPING_COMPLIANCE,
                device.getId());
        // Kazan knows the Mac by its serial number and keeps its findings as open tickets
        Map<String, List<ComplianceDeviceFindingInternal>> findingsOfTheMac = complianceDeviceFindingQueryService
                .getOpenFindingsBySerialNumber(device.getOrganizationId(), List.of(device.getSerialNumber()));
        // The Mac's compliance is built the same way as a row of the list
        List<DeviceComplianceResponse> compliance = buildComplianceRows(List.of(device), findingsOfTheMac);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceFindingQueryServiceLogConstant.COMPLIANCE_MAPPED,
                device.getId(), compliance.get(0).openFindingCount());
        return compliance.get(0);
    }

    /**
     * Purpose:
     * Maps a page of Macs to their compliance, in the given order.
     *
     * Bigger picture:
     * The open findings of every Mac on the page are read from Kazan in one lookup, so a page costs one query
     * however many Macs it shows.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param devices the Macs, all of the organization that asked, in the order to keep
     * @return the compliance of each Mac, in the same order
     */
    public List<DeviceComplianceResponse> toComplianceResponses(List<Device> devices) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                DeviceFindingQueryServiceLogConstant.MAPPING_COMPLIANCE_LIST, devices.size());
        // Kazan knows each Mac by its serial number
        List<String> serialNumbers = selectSerialNumbers(devices);
        // The open findings of every Mac on the page, read in one lookup
        Map<String, List<ComplianceDeviceFindingInternal>> findingsOfEachMac = findOpenFindingsOfEachMac(devices,
                serialNumbers);
        // One compliance per Mac, in the page's order
        List<DeviceComplianceResponse> rows = buildComplianceRows(devices, findingsOfEachMac);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                DeviceFindingQueryServiceLogConstant.COMPLIANCE_LIST_MAPPED, rows.size());
        return rows;
    }

    /** Selects the serial number of each Mac, which Kazan knows it by, in the order the Macs come. */
    private List<String> selectSerialNumbers(List<Device> devices) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceFindingQueryServiceLogConstant.STEP_STARTING,
                "selectSerialNumbers");
        List<String> serialNumbers = new ArrayList<>();
        // Take the serial number of every Mac
        for (Device device : devices) {
            serialNumbers.add(device.getSerialNumber());
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceFindingQueryServiceLogConstant.STEP_FINISHED,
                "selectSerialNumbers");
        return serialNumbers;
    }

    /**
     * Reads the open findings of each Mac by serial number, in one lookup. The Macs of one call all belong to the
     * organization that asked, so the first one names it.
     */
    private Map<String, List<ComplianceDeviceFindingInternal>> findOpenFindingsOfEachMac(List<Device> devices,
                                                                                       List<String> serialNumbers) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceFindingQueryServiceLogConstant.STEP_STARTING,
                "findOpenFindingsOfEachMac");
        Map<String, List<ComplianceDeviceFindingInternal>> findingsOfEachMac = new HashMap<>();
        // No Macs have no findings to read
        if (!devices.isEmpty()) {
            findingsOfEachMac = complianceDeviceFindingQueryService.getOpenFindingsBySerialNumber(
                    devices.get(0).getOrganizationId(), serialNumbers);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceFindingQueryServiceLogConstant.STEP_FINISHED,
                "findOpenFindingsOfEachMac");
        return findingsOfEachMac;
    }

    /**
     * Builds the compliance of each Mac, in the order the Macs come: one row per open finding, in the order Kazan
     * gives them, and their count, the summary the device list shows. Kazan answers a list for every serial number
     * asked, empty when the Mac has no open finding.
     */
    private List<DeviceComplianceResponse> buildComplianceRows(
            List<Device> devices, Map<String, List<ComplianceDeviceFindingInternal>> findingsOfEachMac) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceFindingQueryServiceLogConstant.STEP_STARTING,
                "buildComplianceRows");
        List<DeviceComplianceResponse> rows = new ArrayList<>();
        for (Device device : devices) {
            List<DeviceFindingEmbeddedResponse> openFindings = new ArrayList<>();
            // Describe every open finding of the Mac with what the page needs to link to its Kazan ticket
            for (ComplianceDeviceFindingInternal finding : findingsOfEachMac.get(device.getSerialNumber())) {
                openFindings.add(DeviceFindingEmbeddedResponse.builder()
                        .ticketKey(finding.ticketKey())
                        .title(finding.title())
                        .ruleKey(finding.ruleKey())
                        .priority(finding.priority())
                        .openedAt(finding.openedAt())
                        .build());
            }
            rows.add(DeviceComplianceResponse.builder()
                    .deviceId(device.getId())
                    .openFindingCount(openFindings.size())
                    .openFindings(openFindings)
                    .build());
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceFindingQueryServiceLogConstant.STEP_FINISHED,
                "buildComplianceRows");
        return rows;
    }

    /**
     * Purpose:
     * Maps the verdicts of Cloudflare's posture check to Cloudflare's answer, one score per device, in the order the
     * verdicts come.
     *
     * Bigger picture:
     * Cloudflare reads only the two ends of its 0 to 100 scale here, so a passing device scores 100 and every other
     * scores 0. Cloudflare requires an s2s_id on every score, so a device no Mac matched gets an empty one rather
     * than null.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param verdicts the verdict on each device Cloudflare listed, in the order listed
     * @return the score of each device by Cloudflare's device id, in the same order
     */
    public DevicePostureCheckResponse toPostureCheckResponse(List<DevicePostureVerdict> verdicts) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DevicePostureQueryServiceLogConstant.POSTURE_SCORES_MAPPING,
                verdicts.size());
        // One score per device, keyed by Cloudflare's device id
        Map<String, DevicePostureScoreResponse> scores = buildPostureScores(verdicts);
        DevicePostureCheckResponse response = DevicePostureCheckResponse.builder()
                .scores(scores)
                .build();
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DevicePostureQueryServiceLogConstant.POSTURE_SCORES_MAPPED,
                scores.size());
        return response;
    }

    /**
     * Turns each verdict into Cloudflare's score, in the order the verdicts come: 100 or 0, and the matched Mac's
     * device ID or an empty one for a device no Mac matched.
     */
    private Map<String, DevicePostureScoreResponse> buildPostureScores(List<DevicePostureVerdict> verdicts) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DevicePostureQueryServiceLogConstant.STEP_STARTING,
                "buildPostureScores");
        Map<String, DevicePostureScoreResponse> scores = new LinkedHashMap<>();
        for (DevicePostureVerdict verdict : verdicts) {
            // A device no Mac matched answers an empty Ulak device ID, which Cloudflare requires
            String ulakDeviceId = DevicePostureConstant.UNKNOWN_DEVICE_ID;
            if (verdict.ulakDeviceId() != null) {
                ulakDeviceId = verdict.ulakDeviceId().toString();
            }
            // Only the two ends of Cloudflare's scale are answered
            int score = DevicePostureConstant.SCORE_FAILING;
            if (verdict.passing()) {
                score = DevicePostureConstant.SCORE_PASSING;
            }
            scores.put(verdict.cloudflareDeviceId(), DevicePostureScoreResponse.builder()
                    .ulakDeviceId(ulakDeviceId)
                    .score(score)
                    .build());
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DevicePostureQueryServiceLogConstant.STEP_FINISHED,
                "buildPostureScores");
        return scores;
    }
}

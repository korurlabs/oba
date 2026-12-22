package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

// 4. Internal
import com.korur.oba.dojo.exception.internal.business.BadRequestException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DeviceDeclarationConstant;
import com.korur.oba.shrine.device.constant.DeviceUpdateDeclarationConstant;
import com.korur.oba.shrine.device.constant.service.DeviceDeclarationServiceLogConstant;
import com.korur.oba.shrine.device.entity.DeviceDeclaration;
import com.korur.oba.shrine.device.entity.DeviceDeclarationStatus;
import com.korur.oba.shrine.device.enums.DeviceDeclarationValidity;
import com.korur.oba.shrine.device.exception.ExceptionDomainDeviceError;
import com.korur.oba.shrine.device.repository.DeviceDeclarationRepository;
import com.korur.oba.shrine.device.repository.DeviceDeclarationStatusRepository;
import com.korur.oba.shrine.device.service.DeviceDeclarationStatusService;
import com.korur.oba.shrine.device.service.DeviceInventoryService;

/**
 * Purpose:
 * Implements {@link DeviceDeclarationStatusService}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@Service
@RequiredArgsConstructor
public class DeviceDeclarationStatusServiceImpl implements DeviceDeclarationStatusService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceDeclarationStatusServiceImpl.class);

    // The four lists of the declarations item, one per declaration class.
    private static final List<String> DECLARATION_LISTS = List.of(DeviceDeclarationConstant.STATUS_KEY_ACTIVATIONS,
            DeviceDeclarationConstant.STATUS_KEY_ASSETS, DeviceDeclarationConstant.STATUS_KEY_CONFIGURATIONS,
            DeviceDeclarationConstant.STATUS_KEY_MANAGEMENT);
    // The JSON escape of the NUL character, which PostgreSQL text and JSONB cannot hold. The run of backslash
    // pairs before it must be even, or the backslash belongs to an escaped backslash and the text is kept.
    private static final Pattern ESCAPED_NUL = Pattern.compile("(?<!\\\\)((?:\\\\\\\\)*)\\\\u0000");
    private static final TypeReference<List<Object>> REASONS_TYPE = new TypeReference<>() {
    };

    private final DeviceDeclarationRepository deviceDeclarationRepository;
    private final DeviceDeclarationStatusRepository deviceDeclarationStatusRepository;
    private final DeviceInventoryService deviceInventoryService;
    private final ObjectMapper objectMapper;
    private final LoggingService loggingService;
    private final Clock clock;

    @Override
    @Transactional
    public void saveStatusReport(UUID organizationId, UUID deviceId, String statusReport) {
        // Record which Mac reports, by id only; the report describes the Mac.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceDeclarationServiceLogConstant.STATUS_REPORT_SAVING, deviceId);
        // Read the report the Mac sent.
        JsonNode report = readStatusReport(statusReport, deviceId);
        // The Mac reports its declarations as one status item under management.
        JsonNode reportedDeclarations = report.path(DeviceDeclarationConstant.STATUS_KEY_STATUS_ITEMS)
                .path(DeviceDeclarationConstant.STATUS_KEY_MANAGEMENT)
                .path(DeviceDeclarationConstant.STATUS_KEY_DECLARATIONS);
        // Read the organization's declarations, the only ones a Mac of it is sent.
        List<DeviceDeclaration> declarations =
                deviceDeclarationRepository.findByOrganizationIdOrderByIdentifierAsc(organizationId);
        // Keep the reported status of each declaration the organization has.
        List<DeviceDeclarationStatus> statuses = selectDeclarationStatuses(organizationId, deviceId,
                reportedDeclarations, declarations, Instant.now(clock));
        // The reported list replaces the device's earlier one; a report without it changes nothing.
        boolean replaced = replaceDeclarationStatuses(organizationId, deviceId, reportedDeclarations, statuses);
        // Read the macOS update state and version the report carries, by their status path.
        Map<String, Object> reportedUpdateState = selectReportedUpdateState(report, deviceId);
        // Store them as the device's update inventory; a report without them leaves it as it is.
        recordReportedUpdateState(organizationId, deviceId, reportedUpdateState);
        // Record the outcome by ids and counts only.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceDeclarationServiceLogConstant.STATUS_REPORT_SAVED, deviceId, replaced, statuses.size());
    }

    // A report that is not JSON cannot be stored, so the Mac is told its request was wrong. NUL characters
    // are dropped instead, so that one odd reason does not cost the Mac the rest of its report.
    private JsonNode readStatusReport(String statusReport, UUID deviceId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceDeclarationServiceLogConstant.STATUS_STEP_STARTING, "readStatusReport", deviceId);
        JsonNode report;
        try {
            report = objectMapper.readTree(ESCAPED_NUL.matcher(statusReport).replaceAll("$1"));
        } catch (JacksonException e) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                    DeviceDeclarationServiceLogConstant.STATUS_REPORT_UNREADABLE, deviceId);
            throw new BadRequestException(ExceptionDomainDeviceError.API_STATUS_REPORT_UNREADABLE);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceDeclarationServiceLogConstant.STATUS_STEP_FINISHED,
                "readStatusReport", deviceId, statusReport.length());
        return report;
    }

    // One status per declaration the organization has and the Mac lists with a token Ulak could have handed
    // out; a declaration listed twice keeps its last status, so the unique key of device and declaration holds.
    private List<DeviceDeclarationStatus> selectDeclarationStatuses(UUID organizationId, UUID deviceId,
            JsonNode reportedDeclarations, List<DeviceDeclaration> declarations, Instant reportedAt) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceDeclarationServiceLogConstant.STATUS_STEP_STARTING, "selectDeclarationStatuses", deviceId);
        Map<String, DeviceDeclaration> declarationsByIdentifier = new HashMap<>();
        // Find each declaration of the organization by its identifier.
        for (DeviceDeclaration declaration : declarations) {
            declarationsByIdentifier.put(declaration.getIdentifier(), declaration);
        }
        Map<UUID, DeviceDeclarationStatus> statusesByDeclaration = new LinkedHashMap<>();
        // Look at each of the four lists of the declarations item.
        for (String listKey : DECLARATION_LISTS) {
            // Look at each declaration the Mac lists there.
            for (JsonNode item : reportedDeclarations.path(listKey)) {
                String identifier = item.path(DeviceDeclarationConstant.STATUS_KEY_IDENTIFIER).stringValue(null);
                DeviceDeclaration declaration = declarationsByIdentifier.get(identifier);
                String serverToken = item.path(DeviceDeclarationConstant.STATUS_KEY_SERVER_TOKEN).stringValue(null);
                // Keep only a declaration the organization has, with a token Ulak could have handed out.
                if (declaration != null && serverToken != null
                        && serverToken.length() <= DeviceDeclarationConstant.MAX_SERVER_TOKEN_LENGTH) {
                    JsonNode reportedReasons = item.path(DeviceDeclarationConstant.STATUS_KEY_REASONS);
                    List<Object> reasons = null;
                    // Keep the reasons only when the Mac sent a list of them.
                    if (reportedReasons.isArray()) {
                        reasons = objectMapper.convertValue(reportedReasons, REASONS_TYPE);
                    }
                    String reportedValidity = item.path(DeviceDeclarationConstant.STATUS_KEY_VALID).stringValue(null);
                    statusesByDeclaration.put(declaration.getId(), DeviceDeclarationStatus.builder()
                            .organizationId(organizationId)
                            .deviceId(deviceId)
                            .declarationId(declaration.getId())
                            .serverToken(serverToken)
                            .active(item.path(DeviceDeclarationConstant.STATUS_KEY_ACTIVE).booleanValue(false))
                            .validity(DeviceDeclarationValidity.fromReportedValue(reportedValidity))
                            .reasons(reasons)
                            .reportedAt(reportedAt)
                            .build());
                }
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceDeclarationServiceLogConstant.STATUS_STEP_FINISHED,
                "selectDeclarationStatuses", deviceId, statusesByDeclaration.size());
        return new ArrayList<>(statusesByDeclaration.values());
    }

    // Each update value the report names, by its status path. A Mac reports only the status items that changed,
    // so a value whose own item the report leaves out is not reported and stays as stored; a value missing under
    // its reported item, or one that is not short text, is reported as gone (null), so a stale pending version
    // never outlives its install.
    private Map<String, Object> selectReportedUpdateState(JsonNode report, UUID deviceId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceDeclarationServiceLogConstant.STATUS_STEP_STARTING, "selectReportedUpdateState", deviceId);
        JsonNode statusItems = report.path(DeviceDeclarationConstant.STATUS_KEY_STATUS_ITEMS);
        Map<String, Object> reportedUpdateState = new HashMap<>();
        // Look up each value the inventory keeps, under the status item that carries it.
        for (Map.Entry<String, String> fieldItem : DeviceUpdateDeclarationConstant.REPORTED_UPDATE_FIELD_ITEMS
                .entrySet()) {
            String field = fieldItem.getKey();
            // A dotted status path names the nested report's keys, as a JSON pointer does with slashes.
            String itemPointer = DeviceUpdateDeclarationConstant.JSON_POINTER_SEPARATOR + fieldItem.getValue()
                    .replace(DeviceUpdateDeclarationConstant.STATUS_PATH_SEPARATOR,
                            DeviceUpdateDeclarationConstant.JSON_POINTER_SEPARATOR);
            String valuePointer = DeviceUpdateDeclarationConstant.JSON_POINTER_SEPARATOR + field
                    .replace(DeviceUpdateDeclarationConstant.STATUS_PATH_SEPARATOR,
                            DeviceUpdateDeclarationConstant.JSON_POINTER_SEPARATOR);
            JsonNode item = statusItems.at(itemPointer);
            JsonNode value = statusItems.at(valuePointer);
            boolean shortText = value.isString()
                    && value.stringValue().length() <= DeviceUpdateDeclarationConstant.REPORTED_VALUE_MAX_LENGTH;
            // Keep a short text value; a value of a reported item that is missing or of another shape is gone.
            if (shortText) {
                reportedUpdateState.put(field, value.stringValue());
            } else if (!item.isMissingNode()) {
                reportedUpdateState.put(field, null);
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceDeclarationServiceLogConstant.STATUS_STEP_FINISHED,
                "selectReportedUpdateState", deviceId, reportedUpdateState.size());
        return reportedUpdateState;
    }

    // Most status reports carry only declaration changes, so one without an update value writes nothing.
    private void recordReportedUpdateState(UUID organizationId, UUID deviceId,
            Map<String, Object> reportedUpdateState) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceDeclarationServiceLogConstant.STATUS_STEP_STARTING, "recordReportedUpdateState", deviceId);
        boolean recorded = false;
        // Store the update state only when the report named any of it.
        if (!reportedUpdateState.isEmpty()) {
            deviceInventoryService.recordSoftwareUpdateState(organizationId, deviceId, reportedUpdateState);
            recorded = true;
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceDeclarationServiceLogConstant.STATUS_STEP_FINISHED,
                "recordReportedUpdateState", deviceId, recorded);
    }

    // The reported list replaces the device's earlier one, and the answer says whether it did.
    private boolean replaceDeclarationStatuses(UUID organizationId, UUID deviceId, JsonNode reportedDeclarations,
            List<DeviceDeclarationStatus> statuses) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceDeclarationServiceLogConstant.STATUS_STEP_STARTING, "replaceDeclarationStatuses", deviceId);
        boolean replaced = false;
        // Without the declarations item the report says nothing about them, so the stored statuses stay.
        if (reportedDeclarations.isObject()) {
            // Remove the earlier list before the new rows meet it on the unique key.
            deviceDeclarationStatusRepository.deleteByDeviceIdAndOrganizationId(deviceId, organizationId);
            deviceDeclarationStatusRepository.saveAll(statuses);
            replaced = true;
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceDeclarationServiceLogConstant.STATUS_STEP_FINISHED,
                "replaceDeclarationStatuses", deviceId, replaced);
        return replaced;
    }
}

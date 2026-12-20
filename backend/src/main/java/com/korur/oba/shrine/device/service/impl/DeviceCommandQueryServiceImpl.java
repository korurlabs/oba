package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.service.DeviceCommandServiceLogConstant;
import com.korur.oba.shrine.device.dto.DevicePushTarget;
import com.korur.oba.shrine.device.dto.request.DeviceCommandQueryRequest;
import com.korur.oba.shrine.device.dto.response.DeviceCommandResponse;
import com.korur.oba.shrine.device.entity.DeviceCommand;
import com.korur.oba.shrine.device.entity.DeviceEnrollment;
import com.korur.oba.shrine.device.enums.DeviceEnrollmentStatus;
import com.korur.oba.shrine.device.mapper.DeviceMapper;
import com.korur.oba.shrine.device.repository.DeviceCommandRepository;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRepository;
import com.korur.oba.shrine.device.service.DeviceCommandQueryService;
import com.korur.oba.shrine.device.validator.DeviceValidator;

/**
 * Purpose:
 * Reads the command history of an organization's Macs; see {@link DeviceCommandQueryService}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DeviceCommandQueryServiceImpl implements DeviceCommandQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceCommandQueryServiceImpl.class);

    private final DeviceCommandRepository deviceCommandRepository;
    private final DeviceEnrollmentRepository deviceEnrollmentRepository;
    private final DeviceValidator deviceValidator;
    private final DeviceMapper deviceMapper;
    private final SortResolver sortResolver;
    private final LoggingService loggingService;

    @Override
    public List<DeviceCommand> getCommandHistory(UUID organizationId, UUID deviceId) {
        // Record what was asked.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceCommandServiceLogConstant.COMMAND_HISTORY_READING, deviceId);
        // A device of another organization answers like a missing one, so its id reveals nothing.
        deviceValidator.ensureDeviceExists(organizationId, deviceId);
        // Read every command of the device in the organization, newest first.
        List<DeviceCommand> commandHistory = deviceCommandRepository
                .findByDeviceIdAndOrganizationIdOrderByCreatedAtDescIdDesc(deviceId, organizationId);
        // Record how many commands came back, to explain a history that looks too short.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceCommandServiceLogConstant.COMMAND_HISTORY_READ,
                deviceId, commandHistory.size());
        return commandHistory;
    }

    @Override
    public Page<DeviceCommandResponse> listCommands(UUID organizationId, UUID deviceId,
                                                    DeviceCommandQueryRequest request) {
        // Record which page of which Mac's history is asked for.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, DeviceCommandServiceLogConstant.COMMAND_PAGE_LISTING,
                deviceId, request.getPage(), request.getAmount());
        // A device of another organization answers like a missing one, so its id reveals nothing.
        deviceValidator.ensureDeviceExists(organizationId, deviceId);
        // Read one page of the device's commands in the organization, in the requested order.
        Page<DeviceCommand> pageOfCommands = deviceCommandRepository.findByDeviceIdAndOrganizationId(deviceId,
                organizationId, sortResolver.toPageable(request));
        // Put together what the history shows for each command, with the requesters of the page read at once.
        List<DeviceCommandResponse> commandRows = deviceMapper.toCommandResponses(pageOfCommands.getContent());
        // Keep the page position and the total, so the screen can offer the other pages.
        Page<DeviceCommandResponse> commandPage = new PageImpl<>(commandRows, pageOfCommands.getPageable(),
                pageOfCommands.getTotalElements());
        // Record how many commands the page holds and how many the device has.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, DeviceCommandServiceLogConstant.COMMAND_PAGE_LISTED,
                deviceId, commandRows.size(), commandPage.getTotalElements());
        return commandPage;
    }

    @Override
    public Optional<DevicePushTarget> findPushTarget(UUID organizationId, UUID enrollmentId) {
        // Record what was asked; the token and magic are secrets of the Mac and never logged.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceCommandServiceLogConstant.PUSH_TARGET_READING,
                enrollmentId);
        // Read the enrollment in the organization only, so another tenant's enrollment is never pushed.
        Optional<DeviceEnrollment> enrollment = deviceEnrollmentRepository.findByIdAndOrganizationId(enrollmentId,
                organizationId);
        // Only an ACTIVE enrollment with a token and magic can be woken.
        Optional<DevicePushTarget> pushTarget = selectPushTarget(enrollment);
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceCommandServiceLogConstant.PUSH_TARGET_READ,
                enrollmentId, pushTarget.isPresent());
        return pushTarget;
    }

    /**
     * Purpose:
     * Turns the enrollment into a push target when a push can reach the Mac through it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param enrollment the enrollment read in the organization, empty when it does not exist there
     * @return the push target, empty when the enrollment is missing, not ACTIVE or has no token or magic
     */
    private Optional<DevicePushTarget> selectPushTarget(Optional<DeviceEnrollment> enrollment) {
        if (enrollment.isEmpty()) {
            return Optional.empty();
        }
        DeviceEnrollment found = enrollment.get();
        if (found.getStatus() != DeviceEnrollmentStatus.ACTIVE) {
            return Optional.empty();
        }
        if (found.getPushToken() == null || found.getPushMagic() == null) {
            return Optional.empty();
        }
        return Optional.of(new DevicePushTarget(found.getId(), found.getPushToken(), found.getPushMagic()));
    }
}

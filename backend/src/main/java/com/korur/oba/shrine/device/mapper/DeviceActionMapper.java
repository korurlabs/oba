package com.korur.oba.shrine.device.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// 4. Internal
import com.korur.oba.connect.notification.dto.EmailRequest;
import com.korur.oba.connect.notification.enums.EmailTemplateType;
import com.korur.oba.connect.outbox.dto.OutboxCreateDTO;
import com.korur.oba.connect.outbox.enums.ConnectOutboxSystem;
import com.korur.oba.connect.outbox.enums.OutboxEventType;
import com.korur.oba.shrine.device.constant.DeviceActionConstant;
import com.korur.oba.shrine.device.constant.DeviceConstant;
import com.korur.oba.shrine.device.dto.response.DeviceActionResponse;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceCommand;
import com.korur.oba.shrine.device.helper.DeviceHelper;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Builds the response, the audit values and the OWNER email of a lock or erase, and the response and
 * audit values of a retirement.
 *
 * Bigger picture:
 * None carries the PIN or the payload: the audit values name the serial, the command and the reason,
 * so the trail shows which Mac was locked or wiped and why, the email names the requester and the Mac,
 * and the PIN is read only through the audited reveal.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-22
 */
@Component
@RequiredArgsConstructor
public class DeviceActionMapper {

    private final DeviceHelper deviceHelper;

    /**
     * Maps a queued lock or erase to its response.
     *
     * @param device  the device
     * @param command the queued command
     * @return the response, without the PIN
     */
    public DeviceActionResponse toResponse(Device device, DeviceCommand command) {
        return DeviceActionResponse.builder()
                .deviceId(device.getId())
                .serialNumber(device.getSerialNumber())
                .commandUuid(command.getCommandUuid())
                .requestType(command.getRequestType())
                .status(command.getStatus())
                .deadlineAt(command.getDeadlineAt())
                .build();
    }

    /**
     * Maps a queued lock or erase to the new values of its audit row: the serial, the CommandUUID and
     * the reason, never the PIN.
     *
     * @param device  the device
     * @param command the queued command
     * @param reason  the reason the OWNER gave
     * @return the audit values
     */
    public Map<String, Object> toAuditValues(Device device, DeviceCommand command, String reason) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put(DeviceConstant.AUDIT_FIELD_SERIAL_NUMBER, device.getSerialNumber());
        values.put(DeviceActionConstant.AUDIT_FIELD_COMMAND_UUID, command.getCommandUuid());
        values.put(DeviceActionConstant.AUDIT_FIELD_REASON, reason);
        return values;
    }

    /**
     * Maps a Mac about to be retired to the old values of its retirement's audit row: the owner whose
     * link the retirement ends, so the audit trail shows who used the Mac last.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param device the device before the retirement
     * @return the audit values
     */
    public Map<String, Object> toRetirementOldValues(Device device) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put(DeviceConstant.AUDIT_FIELD_OWNER_USER_ID, device.getOwnerUserId());
        return values;
    }

    /**
     * Maps a queued lock or erase to the outbox event of the email to one OWNER: who asked, and the Mac
     * by name and serial, never the PIN or the reason.
     *
     * @param ownerEmail   the OWNER's email address
     * @param actor        the OWNER who asked for the lock or erase
     * @param device       the device
     * @param templateType DEVICE_LOCK_REQUESTED or DEVICE_ERASE_REQUESTED
     * @return the outbox event
     */
    public OutboxCreateDTO toActionRequestedEmail(String ownerEmail, User actor, Device device,
            EmailTemplateType templateType) {
        Map<String, String> variables = new LinkedHashMap<>();
        variables.put(DeviceActionConstant.EMAIL_VARIABLE_REQUESTED_BY, actor.getEmail());
        variables.put(DeviceActionConstant.EMAIL_VARIABLE_DEVICE_NAME, deviceHelper.selectDisplayName(device));
        variables.put(DeviceActionConstant.EMAIL_VARIABLE_SERIAL_NUMBER, device.getSerialNumber());
        EmailRequest emailRequest = new EmailRequest(null, List.of(ownerEmail), templateType, variables, null);
        return new OutboxCreateDTO(emailRequest, OutboxEventType.ULAK_DEVICE_OWNER_EMAIL,
                ConnectOutboxSystem.NOTIFICATION);
    }
}

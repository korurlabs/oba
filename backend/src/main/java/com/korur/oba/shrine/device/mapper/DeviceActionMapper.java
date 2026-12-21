package com.korur.oba.shrine.device.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party

// 3. Java SDK
import java.util.LinkedHashMap;
import java.util.Map;

// 4. Internal
import com.korur.oba.shrine.device.constant.DeviceActionConstant;
import com.korur.oba.shrine.device.constant.DeviceConstant;
import com.korur.oba.shrine.device.dto.response.DeviceActionResponse;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceCommand;

/**
 * Purpose:
 * Builds the response and the audit values of a lock or erase.
 *
 * Bigger picture:
 * Neither carries the PIN or the payload: the audit values name the serial, the command and the reason,
 * so the trail shows which Mac was locked or wiped and why, and the PIN is read only through the audited
 * reveal.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@Component
public class DeviceActionMapper {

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
}

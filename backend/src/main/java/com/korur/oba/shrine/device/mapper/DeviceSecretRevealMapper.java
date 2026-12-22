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
import com.korur.oba.shrine.device.constant.DeviceConstant;
import com.korur.oba.shrine.device.constant.DeviceSecretRevealConstant;
import com.korur.oba.shrine.device.dto.response.DeviceFileVaultKeyRevealResponse;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceFileVaultKey;
import com.korur.oba.shrine.device.helper.DeviceHelper;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Builds the response, the audit values and the OWNER emails of a secret reveal.
 *
 * Bigger picture:
 * Only the response carries the secret. The audit values and the emails name the device, the serial,
 * the reason and the person who revealed it, so the other OWNERs can tell whether the reveal was theirs
 * to expect.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-22
 */
@Component
@RequiredArgsConstructor
public class DeviceSecretRevealMapper {

    private final DeviceHelper deviceHelper;

    /**
     * Maps a revealed FileVault key to its response.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-22
     * @param device            the device
     * @param key               the escrowed key row
     * @param recoveryKey       the opened recovery key
     * @param rotationRequested whether the Mac has been asked to replace the key
     * @return the response
     */
    public DeviceFileVaultKeyRevealResponse toFileVaultKeyRevealResponse(Device device, DeviceFileVaultKey key,
            String recoveryKey, boolean rotationRequested) {
        return DeviceFileVaultKeyRevealResponse.builder()
                .deviceId(device.getId())
                .serialNumber(device.getSerialNumber())
                .recoveryKey(recoveryKey)
                .escrowedAt(key.getEscrowedAt())
                .rotationRequested(rotationRequested)
                .build();
    }

    /**
     * Maps a reveal to the new values of its audit row: the serial, the reason and whether the Mac has
     * been asked to replace the key, never the secret.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-22
     * @param device            the device
     * @param reason            the reason the OWNER gave
     * @param rotationRequested whether the Mac has been asked to replace the key
     * @return the audit values
     */
    public Map<String, Object> toRevealAuditValues(Device device, String reason, boolean rotationRequested) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put(DeviceConstant.AUDIT_FIELD_SERIAL_NUMBER, device.getSerialNumber());
        values.put(DeviceSecretRevealConstant.AUDIT_FIELD_REASON, reason);
        values.put(DeviceSecretRevealConstant.AUDIT_FIELD_ROTATION_REQUESTED, rotationRequested);
        return values;
    }

    /**
     * Maps a FileVault key reveal to the outbox event of the email to one OWNER.
     *
     * @param ownerEmail the OWNER's email address
     * @param actor      the OWNER who revealed the key
     * @param device     the device
     * @param reason     the reason the OWNER gave
     * @return the outbox event
     */
    public OutboxCreateDTO toFileVaultKeyRevealedEmail(String ownerEmail, User actor, Device device, String reason) {
        // The Mac by the name it reported, or by its serial when it never reported one.
        String deviceName = deviceHelper.selectDisplayName(device);
        Map<String, String> variables = new LinkedHashMap<>();
        variables.put(DeviceSecretRevealConstant.EMAIL_VARIABLE_REVEALED_BY, actor.getEmail());
        variables.put(DeviceSecretRevealConstant.EMAIL_VARIABLE_DEVICE_NAME, deviceName);
        variables.put(DeviceSecretRevealConstant.EMAIL_VARIABLE_SERIAL_NUMBER, device.getSerialNumber());
        variables.put(DeviceSecretRevealConstant.EMAIL_VARIABLE_REASON, reason);
        EmailRequest emailRequest = new EmailRequest(null, List.of(ownerEmail),
                EmailTemplateType.DEVICE_FILEVAULT_KEY_REVEALED, variables, null);
        return new OutboxCreateDTO(emailRequest, OutboxEventType.ULAK_DEVICE_OWNER_EMAIL,
                ConnectOutboxSystem.NOTIFICATION);
    }
}

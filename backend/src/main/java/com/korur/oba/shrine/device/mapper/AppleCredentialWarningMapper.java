package com.korur.oba.shrine.device.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 3. Java SDK
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// 4. Internal
import com.korur.oba.connect.apple.enums.AppleExpiringCredential;
import com.korur.oba.connect.apple.event.AppleCredentialEndingEvent;
import com.korur.oba.connect.notification.dto.EmailRequest;
import com.korur.oba.connect.notification.enums.EmailTemplateType;
import com.korur.oba.connect.outbox.dto.OutboxCreateDTO;
import com.korur.oba.connect.outbox.enums.ConnectOutboxSystem;
import com.korur.oba.connect.outbox.enums.OutboxEventType;
import com.korur.oba.shrine.device.constant.AppleCredentialWarningConstant;

/**
 * Purpose:
 * Builds the email that a credential of an organization's Apple connection ends.
 *
 * Bigger picture:
 * The email names the credential, the day it ends, what stops working and how to renew it; it never holds
 * a key, a certificate body or the server token.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Component
public class AppleCredentialWarningMapper {

    /**
     * Maps an ending credential to the outbox event of the email to one OWNER or ADMIN.
     *
     * @param recipientEmail the recipient's email address
     * @param event          the ending credential
     * @param thresholdDays  the threshold reached, 0 once the credential has ended
     * @return the outbox event
     */
    public OutboxCreateDTO toWarningEmail(String recipientEmail, AppleCredentialEndingEvent event,
                                          int thresholdDays) {
        AppleExpiringCredential credential = event.credential();
        // An ended credential already affects the Macs; the email says so instead of a date to come.
        String state = selectState(thresholdDays);
        // The day it ends, in UTC like the stored end.
        String endDate = LocalDate.ofInstant(event.notAfter(), ZoneOffset.UTC)
                + AppleCredentialWarningConstant.EMAIL_DATE_ZONE_SUFFIX;
        Map<String, String> variables = new LinkedHashMap<>();
        variables.put(AppleCredentialWarningConstant.EMAIL_VARIABLE_CREDENTIAL_NAME, credential.getDisplayName());
        variables.put(AppleCredentialWarningConstant.EMAIL_VARIABLE_STATE, state);
        variables.put(AppleCredentialWarningConstant.EMAIL_VARIABLE_END_DATE, endDate);
        variables.put(AppleCredentialWarningConstant.EMAIL_VARIABLE_CONSEQUENCE, credential.getConsequence());
        variables.put(AppleCredentialWarningConstant.EMAIL_VARIABLE_ACTION, credential.getAction());
        EmailRequest emailRequest = new EmailRequest(null, List.of(recipientEmail),
                EmailTemplateType.APPLE_CREDENTIAL_ENDING, variables, null);
        return new OutboxCreateDTO(emailRequest, OutboxEventType.ULAK_APPLE_CREDENTIAL_EMAIL,
                ConnectOutboxSystem.NOTIFICATION);
    }

    private static String selectState(int thresholdDays) {
        if (thresholdDays == 0) {
            return AppleCredentialWarningConstant.EMAIL_STATE_ENDED;
        }
        return AppleCredentialWarningConstant.EMAIL_STATE_ENDING;
    }
}

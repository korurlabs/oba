package com.korur.oba.connect.alertmanager.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.HashMap;
import java.util.List;
import java.util.Map;

// 4. Internal
import com.korur.oba.connect.alertmanager.constant.AlertmanagerConstant;
import com.korur.oba.connect.alertmanager.dto.AlertmanagerPrincipal;
import com.korur.oba.connect.alertmanager.dto.request.AlertmanagerAlertRequest;
import com.korur.oba.connect.alertmanager.constant.service.AlertmanagerWebhookServiceLogConstant;
import com.korur.oba.connect.alertmanager.dto.request.AlertmanagerWebhookRequest;
import com.korur.oba.connect.alertmanager.dto.response.AlertmanagerWebhookResponse;
import com.korur.oba.connect.alertmanager.service.AlertmanagerNotificationHandler;
import com.korur.oba.connect.alertmanager.service.AlertmanagerWebhookService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Hands each notification to the app's {@link AlertmanagerNotificationHandler}.
 * It opens no transaction of its own: the handler owns the unit of work, so a
 * failure rolls back exactly what the handler wrote.
 */
@Service
@RequiredArgsConstructor
public class AlertmanagerWebhookServiceImpl implements AlertmanagerWebhookService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AlertmanagerWebhookServiceImpl.class);

    private final AlertmanagerNotificationHandler alertmanagerNotificationHandler;
    private final LoggingService loggingService;

    /**
     * Delegates one notification; see the interface for the contract.
     */
    @Override
    public AlertmanagerWebhookResponse processNotification(
            AlertmanagerPrincipal principal, AlertmanagerWebhookRequest request) {
        loggingService.debug(
                LOG_PREFIX,
                LogLayer.SERVICE,
                AlertmanagerWebhookServiceLogConstant.NOTIFICATION_DELEGATED,
                request.alerts().size());

        AlertmanagerWebhookRequest routed = principal.pinnedSystem() == null
                ? request
                : withSystem(request, principal.pinnedSystem());
        return alertmanagerNotificationHandler.handle(principal.organizationId(), routed);
    }

    /**
     * Copies the notification with every alert's system label set to the pinned
     * system. The alert map routes by that label, so a sender with a pinned
     * system cannot reach another system's board by labelling its alerts.
     */
    private static AlertmanagerWebhookRequest withSystem(AlertmanagerWebhookRequest request, String system) {
        List<AlertmanagerAlertRequest> alerts = request.alerts().stream()
                .map(alert -> {
                    Map<String, String> labels =
                            alert.labels() == null ? new HashMap<>() : new HashMap<>(alert.labels());
                    labels.put(AlertmanagerConstant.LABEL_SYSTEM, system);
                    return new AlertmanagerAlertRequest(alert.status(), labels, alert.annotations(),
                            alert.startsAt(), alert.endsAt(), alert.generatorURL(), alert.fingerprint());
                })
                .toList();
        return new AlertmanagerWebhookRequest(request.version(), request.groupKey(), request.truncatedAlerts(),
                request.status(), request.receiver(), request.groupLabels(), request.commonLabels(),
                request.commonAnnotations(), request.externalURL(), alerts);
    }
}

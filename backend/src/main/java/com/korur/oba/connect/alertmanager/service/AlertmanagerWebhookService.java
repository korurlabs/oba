package com.korur.oba.connect.alertmanager.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.connect.alertmanager.dto.AlertmanagerPrincipal;
import com.korur.oba.connect.alertmanager.dto.request.AlertmanagerWebhookRequest;
import com.korur.oba.connect.alertmanager.dto.response.AlertmanagerWebhookResponse;

/**
 * Intake of Alertmanager notifications: passes each authenticated notification to
 * the app that consumes alerts.
 */
public interface AlertmanagerWebhookService {

    /**
     * Processes one notification by handing it to the one
     * {@link AlertmanagerNotificationHandler}, within the caller's organization,
     * and returning its counts unchanged. When the caller has a pinned system,
     * every alert's system label is set to it first, so that caller reaches only
     * the board mapped to its system.
     *
     * @param principal the caller named by the token that authenticated the call
     * @param request   the notification
     * @return the created and ignored counts
     */
    AlertmanagerWebhookResponse processNotification(AlertmanagerPrincipal principal, AlertmanagerWebhookRequest request);
}

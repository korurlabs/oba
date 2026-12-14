package com.korur.oba.connect.alertmanager.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.alertmanager.dto.AlertmanagerPrincipal;
import com.korur.oba.connect.alertmanager.dto.request.AlertmanagerAlertRequest;
import com.korur.oba.connect.alertmanager.dto.request.AlertmanagerWebhookRequest;
import com.korur.oba.connect.alertmanager.dto.response.AlertmanagerWebhookResponse;
import com.korur.oba.connect.alertmanager.enums.AlertmanagerSender;
import com.korur.oba.connect.alertmanager.service.AlertmanagerNotificationHandler;
import com.korur.oba.dojo.logging.service.LoggingService;

@ExtendWith(MockitoExtension.class)
class AlertmanagerWebhookServiceImplUnitTest {

    private final UUID organizationId = UUID.randomUUID();
    private final AlertmanagerPrincipal inCluster =
            new AlertmanagerPrincipal(organizationId, AlertmanagerSender.IN_CLUSTER, null);

    @Mock
    private AlertmanagerNotificationHandler handler;

    @Mock
    private LoggingService loggingService;

    private static AlertmanagerWebhookRequest request() {
        AlertmanagerAlertRequest alert =
                new AlertmanagerAlertRequest("firing", null, null, Instant.now(), null, null, "fp1");
        return new AlertmanagerWebhookRequest("4", null, null, null, null, null, null, null, null, List.of(alert));
    }

    @Test
    void processNotification_handsRequestToHandlerAndReturnsItsResponse() {
        AlertmanagerWebhookRequest request = request();
        AlertmanagerWebhookResponse expected = new AlertmanagerWebhookResponse(1, 2);
        when(handler.handle(organizationId, request)).thenReturn(expected);
        AlertmanagerWebhookServiceImpl service = new AlertmanagerWebhookServiceImpl(handler, loggingService);

        AlertmanagerWebhookResponse response = service.processNotification(inCluster, request);

        assertThat(response).isSameAs(expected);
        verify(handler).handle(organizationId, request);
    }

    @Test
    void processNotification_handlerThrows_propagatesException() {
        AlertmanagerWebhookRequest request = request();
        IllegalStateException failure = new IllegalStateException("handler failed");
        when(handler.handle(organizationId, request)).thenThrow(failure);
        AlertmanagerWebhookServiceImpl service = new AlertmanagerWebhookServiceImpl(handler, loggingService);

        assertThatThrownBy(() -> service.processNotification(inCluster, request)).isSameAs(failure);
    }

    @Test
    void processNotification_pinnedSystem_replacesEverySystemLabelBeforeHandling() {
        AlertmanagerAlertRequest labelled = new AlertmanagerAlertRequest("firing",
                Map.of("alertname", "Down", "system", "platform"), null, Instant.now(), null, null, "fp1");
        AlertmanagerAlertRequest unlabelled =
                new AlertmanagerAlertRequest("firing", null, null, Instant.now(), null, null, "fp2");
        AlertmanagerWebhookRequest request = new AlertmanagerWebhookRequest(
                "4", null, null, null, null, null, null, null, null, List.of(labelled, unlabelled));
        AlertmanagerPrincipal external =
                new AlertmanagerPrincipal(organizationId, AlertmanagerSender.EXTERNAL, "fepatex");
        ArgumentCaptor<AlertmanagerWebhookRequest> handled = ArgumentCaptor.forClass(AlertmanagerWebhookRequest.class);
        when(handler.handle(eq(organizationId), any())).thenReturn(new AlertmanagerWebhookResponse(2, 0));
        AlertmanagerWebhookServiceImpl service = new AlertmanagerWebhookServiceImpl(handler, loggingService);

        service.processNotification(external, request);

        verify(handler).handle(eq(organizationId), handled.capture());
        List<AlertmanagerAlertRequest> alerts = handled.getValue().alerts();
        assertThat(alerts).extracting(alert -> alert.labels().get("system")).containsExactly("fepatex", "fepatex");
        assertThat(alerts.get(0).labels()).containsEntry("alertname", "Down");
        assertThat(alerts).extracting(AlertmanagerAlertRequest::fingerprint).containsExactly("fp1", "fp2");
    }
}

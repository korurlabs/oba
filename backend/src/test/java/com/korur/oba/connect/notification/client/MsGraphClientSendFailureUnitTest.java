package com.korur.oba.connect.notification.client;

// 1. Framework-level
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

// 2. Third-party
import com.microsoft.graph.models.odataerrors.ODataError;

// 4. Internal
import com.korur.oba.connect.notification.exception.ExceptionDomainNotificationError;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;

class MsGraphClientSendFailureUnitTest {

    private static ODataError graphError(int status) {
        ODataError error = mock(ODataError.class);
        when(error.getResponseStatusCode()).thenReturn(status);
        return error;
    }

    @Test
    void graphAnswered403_returnsMailSendForbidden() {
        // Act
        BadGatewayException result = MsGraphClient.sendFailure(graphError(403));

        // Assert
        assertThat(result.getErrorCode())
                .isEqualTo(ExceptionDomainNotificationError.UPS_MS_GRAPH_MAIL_SEND_FORBIDDEN.getCode());
    }

    @Test
    void graphAnsweredAnotherError_returnsUpstreamError() {
        // Act
        BadGatewayException result = MsGraphClient.sendFailure(graphError(500));

        // Assert
        assertThat(result.getErrorCode())
                .isEqualTo(ExceptionDomainNotificationError.UPS_MS_GRAPH_COMMUNICATION.getCode());
    }

    @Test
    void graphUnreachable_returnsUpstreamError() {
        // Act
        BadGatewayException result = MsGraphClient.sendFailure(new IllegalStateException("connection reset"));

        // Assert
        assertThat(result.getErrorCode())
                .isEqualTo(ExceptionDomainNotificationError.UPS_MS_GRAPH_COMMUNICATION.getCode());
    }
}

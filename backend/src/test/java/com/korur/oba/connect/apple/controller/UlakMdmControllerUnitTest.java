package com.korur.oba.connect.apple.controller;

// 1. Framework-level
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

// 2. Third-party
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.dto.UlakDevicePrincipal;
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.connect.apple.helper.AppleMdmPlistHelper;
import com.korur.oba.dojo.exception.internal.business.BadRequestException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.dto.DeviceCheckInMessage;
import com.korur.oba.shrine.device.enums.DeviceCheckInMessageType;
import com.korur.oba.shrine.device.service.DeviceCheckInService;

/**
 * Unit tests of the MDM check-in endpoint.
 *
 * @docType TEST
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("The MDM check-in endpoint")
class UlakMdmControllerUnitTest {

    private static final UlakDevicePrincipal PRINCIPAL = new UlakDevicePrincipal(UUID.randomUUID(),
            UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
    private static final byte[] BODY = {1, 2, 3};

    @Mock
    private AppleMdmPlistHelper appleMdmPlistHelper;

    @Mock
    private DeviceCheckInService deviceCheckInService;

    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private UlakMdmController controller;

    @Nested
    @DisplayName("checkIn")
    class CheckIn {

        @Test
        @DisplayName("A readable message is handled for the signer and answered 200 with an empty body")
        void handledMessage_returnsEmptyOk() {
            DeviceCheckInMessage message = new DeviceCheckInMessage(DeviceCheckInMessageType.CHECK_OUT, null, null,
                    null, null, null, null, null, null, null, false, false);
            when(appleMdmPlistHelper.readCheckIn(BODY)).thenReturn(message);

            ResponseEntity<Void> response = controller.checkIn(PRINCIPAL, BODY);

            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertNull(response.getBody());
            verify(deviceCheckInService).checkIn(PRINCIPAL, message);
        }

        @Test
        @DisplayName("An unreadable message is refused before the device domain runs")
        void unreadableMessage_isRefused() {
            when(appleMdmPlistHelper.readCheckIn(BODY))
                    .thenThrow(new BadRequestException(ExceptionDomainAppleError.API_APPLE_MDM_MESSAGE_UNREADABLE));

            assertThrows(BadRequestException.class, () -> controller.checkIn(PRINCIPAL, BODY));

            verifyNoInteractions(deviceCheckInService);
        }
    }
}

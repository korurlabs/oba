package com.korur.oba.connect.apple.controller;

// 1. Framework-level
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.dto.UlakDevicePrincipal;
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.connect.apple.helper.AppleMdmPlistHelper;
import com.korur.oba.dojo.exception.internal.business.BadRequestException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.dto.DeviceCheckInMessage;
import com.korur.oba.shrine.device.dto.DeviceConnectMessage;
import com.korur.oba.shrine.device.enums.DeviceConnectStatus;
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

        private DeviceCheckInMessage readsAs(DeviceCheckInMessageType messageType) {
            DeviceCheckInMessage message = new DeviceCheckInMessage(messageType, null, null, null, null, null, null,
                    null, null, null, false, false, null, null);
            when(appleMdmPlistHelper.readCheckIn(BODY)).thenReturn(message);
            return message;
        }

        @Test
        @DisplayName("A CheckOut is handled for the signer and answered 200 with an empty body")
        void checkOut_returnsEmptyOk() {
            // Arrange
            DeviceCheckInMessage message = readsAs(DeviceCheckInMessageType.CHECK_OUT);

            // Act
            ResponseEntity<byte[]> response = controller.checkIn(PRINCIPAL, BODY);

            // Assert
            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertNull(response.getBody());
            verify(deviceCheckInService).checkOut(PRINCIPAL, message);
        }

        @Test
        @DisplayName("A DeclarativeManagement is answered 200 with the JSON body of the check-in service")
        void declarativeManagement_returnsJsonBody() {
            // Arrange
            DeviceCheckInMessage message = readsAs(DeviceCheckInMessageType.DECLARATIVE_MANAGEMENT);
            byte[] answer = "{}".getBytes(StandardCharsets.UTF_8);
            when(deviceCheckInService.answerDeclarativeManagement(PRINCIPAL, message))
                    .thenReturn(Optional.of(answer));

            // Act
            ResponseEntity<byte[]> response = controller.checkIn(PRINCIPAL, BODY);

            // Assert
            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertEquals(MediaType.APPLICATION_JSON, response.getHeaders().getContentType());
            assertEquals(answer, response.getBody());
            verify(deviceCheckInService, never()).authenticate(any(), any());
            verify(deviceCheckInService, never()).checkOut(any(), any());
        }

        @Test
        @DisplayName("A DeclarativeManagement with no answer, a status report, is answered 200 with an empty body")
        void declarativeManagementWithoutAnswer_returnsEmptyOk() {
            // Arrange
            DeviceCheckInMessage message = readsAs(DeviceCheckInMessageType.DECLARATIVE_MANAGEMENT);
            when(deviceCheckInService.answerDeclarativeManagement(PRINCIPAL, message)).thenReturn(Optional.empty());

            // Act
            ResponseEntity<byte[]> response = controller.checkIn(PRINCIPAL, BODY);

            // Assert
            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertNull(response.getBody());
            assertNull(response.getHeaders().getContentType());
        }

        @Test
        @DisplayName("An Authenticate goes to the Authenticate transition")
        void authenticate_appliesAuthenticate() {
            // Arrange
            DeviceCheckInMessage message = readsAs(DeviceCheckInMessageType.AUTHENTICATE);

            // Act
            controller.checkIn(PRINCIPAL, BODY);

            // Assert
            verify(deviceCheckInService).authenticate(PRINCIPAL, message);
        }

        @Test
        @DisplayName("A UserAuthenticate goes to the Authenticate transition, which refuses a user channel")
        void userAuthenticate_appliesAuthenticate() {
            // Arrange
            DeviceCheckInMessage message = readsAs(DeviceCheckInMessageType.USER_AUTHENTICATE);

            // Act
            controller.checkIn(PRINCIPAL, BODY);

            // Assert
            verify(deviceCheckInService).authenticate(PRINCIPAL, message);
        }

        @Test
        @DisplayName("A TokenUpdate goes to the TokenUpdate transition")
        void tokenUpdate_appliesTokenUpdate() {
            // Arrange
            DeviceCheckInMessage message = readsAs(DeviceCheckInMessageType.TOKEN_UPDATE);

            // Act
            controller.checkIn(PRINCIPAL, BODY);

            // Assert
            verify(deviceCheckInService).updateToken(PRINCIPAL, message);
        }

        @Test
        @DisplayName("An unreadable message is refused before the device domain runs")
        void unreadableMessage_throwsBadRequest() {
            // Arrange: the body cannot be read as a check-in message
            when(appleMdmPlistHelper.readCheckIn(BODY))
                    .thenThrow(new BadRequestException(ExceptionDomainAppleError.API_APPLE_MDM_MESSAGE_UNREADABLE));

            // Act and Assert: the refusal reaches the caller and the device domain never runs
            assertThrows(BadRequestException.class, () -> controller.checkIn(PRINCIPAL, BODY));
            verifyNoInteractions(deviceCheckInService);
        }
    }

    @Nested
    @DisplayName("connect")
    class Connect {

        @Test
        @DisplayName("A waiting command is answered 200 with its property list")
        void waitingCommand_returnsCommandPlist() {
            // Arrange
            DeviceConnectMessage message = new DeviceConnectMessage(DeviceConnectStatus.IDLE, null, null, null);
            byte[] command = {4, 5, 6};
            when(appleMdmPlistHelper.readConnect(BODY)).thenReturn(message);
            when(deviceCheckInService.connect(PRINCIPAL, message)).thenReturn(Optional.of(command));

            // Act
            ResponseEntity<byte[]> response = controller.connect(PRINCIPAL, BODY);

            // Assert
            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertEquals(MediaType.APPLICATION_XML, response.getHeaders().getContentType());
            assertEquals(command, response.getBody());
        }

        @Test
        @DisplayName("No waiting command is answered 200 with an empty body")
        void noCommand_returnsEmptyOk() {
            // Arrange
            DeviceConnectMessage message = new DeviceConnectMessage(DeviceConnectStatus.IDLE, null, null, null);
            when(appleMdmPlistHelper.readConnect(BODY)).thenReturn(message);
            when(deviceCheckInService.connect(PRINCIPAL, message)).thenReturn(Optional.empty());

            // Act
            ResponseEntity<byte[]> response = controller.connect(PRINCIPAL, BODY);

            // Assert
            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertNull(response.getBody());
        }
    }
}

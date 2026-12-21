package com.korur.oba.shrine.device.service.impl;

// 2. Third-party
import org.apache.commons.codec.digest.DigestUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.service.AppleConnectionQueryService;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.entity.DeviceProfile;
import com.korur.oba.shrine.device.repository.DeviceProfileRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DeviceProfileServiceImplUnitTest {

    private static final UUID ORGANIZATION_ID = UUID.randomUUID();
    private static final String IDENTIFIER = "com.korur.ulak.passcode";
    private static final String DISPLAY_NAME = "Passcode";
    private static final String PAYLOAD = "<plist><dict><key>PayloadIdentifier</key></dict></plist>";
    private static final byte[] SIGNED = {1, 2, 3};

    @Mock
    private DeviceProfileRepository deviceProfileRepository;

    @Mock
    private AppleConnectionQueryService appleConnectionQueryService;

    @Mock
    private LoggingService loggingService;

    private DeviceProfileServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new DeviceProfileServiceImpl(deviceProfileRepository, appleConnectionQueryService, loggingService);
    }

    private static DeviceProfile aStoredProfile(int version, String payload) {
        DeviceProfile profile = DeviceProfile.builder()
                .organizationId(ORGANIZATION_ID)
                .identifier(IDENTIFIER)
                .displayName(DISPLAY_NAME)
                .version(version)
                .payloadPlist(payload)
                .payloadSha256(DigestUtils.sha256Hex(payload.getBytes(StandardCharsets.UTF_8)))
                .signedProfileBase64("c3RvcmVk")
                .build();
        profile.setId(UUID.randomUUID());
        return profile;
    }

    @Nested
    @DisplayName("saveProfile")
    class SaveProfile {

        @Test
        @DisplayName("A first save stores version 1 with its hash and the signed bytes")
        void firstSave_storesVersionOneSigned() {
            // Arrange: no profile with the identifier yet.
            when(deviceProfileRepository.findByOrganizationIdAndIdentifier(ORGANIZATION_ID, IDENTIFIER))
                    .thenReturn(Optional.empty());
            when(appleConnectionQueryService.signProfile(ORGANIZATION_ID, PAYLOAD.getBytes(StandardCharsets.UTF_8)))
                    .thenReturn(SIGNED);
            when(deviceProfileRepository.save(any(DeviceProfile.class))).thenAnswer(call -> call.getArgument(0));

            // Act
            DeviceProfile saved = service.saveProfile(ORGANIZATION_ID, IDENTIFIER, DISPLAY_NAME, PAYLOAD);

            // Assert
            assertThat(saved.getVersion()).isEqualTo(1);
            assertThat(saved.getOrganizationId()).isEqualTo(ORGANIZATION_ID);
            assertThat(saved.getIdentifier()).isEqualTo(IDENTIFIER);
            assertThat(saved.getPayloadSha256())
                    .isEqualTo(DigestUtils.sha256Hex(PAYLOAD.getBytes(StandardCharsets.UTF_8)));
            assertThat(saved.getSignedProfileBase64()).isEqualTo(Base64.getEncoder().encodeToString(SIGNED));
        }

        @Test
        @DisplayName("The same payload and name saved again keep the version and are not signed again")
        void samePayload_keepsTheVersion() {
            // Arrange: the stored profile has the same content.
            DeviceProfile stored = aStoredProfile(3, PAYLOAD);
            when(deviceProfileRepository.findByOrganizationIdAndIdentifier(ORGANIZATION_ID, IDENTIFIER))
                    .thenReturn(Optional.of(stored));

            // Act
            DeviceProfile saved = service.saveProfile(ORGANIZATION_ID, IDENTIFIER, DISPLAY_NAME, PAYLOAD);

            // Assert
            assertThat(saved).isSameAs(stored);
            assertThat(saved.getVersion()).isEqualTo(3);
            verify(appleConnectionQueryService, never()).signProfile(any(), any());
            verify(deviceProfileRepository, never()).save(any());
        }

        @Test
        @DisplayName("A changed payload raises the version by one and replaces the signature")
        void changedPayload_raisesTheVersion() {
            // Arrange: the stored profile has older content.
            DeviceProfile stored = aStoredProfile(3, "<plist>older</plist>");
            when(deviceProfileRepository.findByOrganizationIdAndIdentifier(ORGANIZATION_ID, IDENTIFIER))
                    .thenReturn(Optional.of(stored));
            when(appleConnectionQueryService.signProfile(ORGANIZATION_ID, PAYLOAD.getBytes(StandardCharsets.UTF_8)))
                    .thenReturn(SIGNED);
            when(deviceProfileRepository.save(stored)).thenReturn(stored);

            // Act
            DeviceProfile saved = service.saveProfile(ORGANIZATION_ID, IDENTIFIER, DISPLAY_NAME, PAYLOAD);

            // Assert
            assertThat(saved.getVersion()).isEqualTo(4);
            assertThat(saved.getPayloadPlist()).isEqualTo(PAYLOAD);
            assertThat(saved.getSignedProfileBase64()).isEqualTo(Base64.getEncoder().encodeToString(SIGNED));
        }

        @Test
        @DisplayName("A changed name with the same payload also raises the version")
        void changedName_raisesTheVersion() {
            // Arrange: same payload, other name.
            DeviceProfile stored = aStoredProfile(1, PAYLOAD);
            when(deviceProfileRepository.findByOrganizationIdAndIdentifier(ORGANIZATION_ID, IDENTIFIER))
                    .thenReturn(Optional.of(stored));
            when(appleConnectionQueryService.signProfile(ORGANIZATION_ID, PAYLOAD.getBytes(StandardCharsets.UTF_8)))
                    .thenReturn(SIGNED);
            when(deviceProfileRepository.save(stored)).thenReturn(stored);

            // Act
            DeviceProfile saved = service.saveProfile(ORGANIZATION_ID, IDENTIFIER, "Screen lock", PAYLOAD);

            // Assert
            assertThat(saved.getVersion()).isEqualTo(2);
            assertThat(saved.getDisplayName()).isEqualTo("Screen lock");
        }
    }
}

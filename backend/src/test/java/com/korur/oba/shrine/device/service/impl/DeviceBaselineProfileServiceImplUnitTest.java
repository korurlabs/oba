package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.dto.DeviceBaselineEntry;
import com.korur.oba.shrine.device.entity.DeviceProfile;
import com.korur.oba.shrine.device.helper.DeviceBaselineProfileHelper;
import com.korur.oba.shrine.device.service.DeviceBaselineQueryService;
import com.korur.oba.shrine.device.service.DeviceProfileService;

/**
 * Purpose:
 * Pins how the baseline profiles are stored: built from the effective baseline, saved under their fixed
 * identifiers, and nothing saved past a refused signature.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Storing the baseline profiles")
class DeviceBaselineProfileServiceImplUnitTest {

    private static final String FIREWALL_IDENTIFIER = "com.korur.ulak.baseline.firewall";
    private static final String PASSCODE_IDENTIFIER = "com.korur.ulak.baseline.passcode";

    private final UUID organizationId = UUID.randomUUID();

    @Mock
    private DeviceBaselineQueryService deviceBaselineQueryService;

    @Mock
    private DeviceProfileService deviceProfileService;

    @Mock
    private LoggingService loggingService;

    private DeviceBaselineProfileHelper helper;

    private DeviceBaselineProfileServiceImpl service;

    @BeforeEach
    void setUp() {
        helper = new DeviceBaselineProfileHelper(loggingService);
        service = new DeviceBaselineProfileServiceImpl(deviceBaselineQueryService, helper, deviceProfileService,
                loggingService);
    }

    private DeviceProfile aStoredProfile(String identifier, int version) {
        return DeviceProfile.builder().id(UUID.randomUUID()).organizationId(organizationId).identifier(identifier)
                .version(version).build();
    }

    @Nested
    @DisplayName("Saving the baseline profiles")
    class SaveBaselineProfiles {

        @Test
        @DisplayName("Both profiles are saved under their fixed identifiers and returned firewall first")
        void baseline_savesBothProfilesUnderFixedIdentifiers() {
            // Arrange: the organization follows the defaults, and both profiles store a version.
            DeviceBaselineEntry baseline = new DeviceBaselineEntry(true, true, 300, 12, 14, "14.0", true);
            when(deviceBaselineQueryService.getEffectiveBaseline(organizationId)).thenReturn(baseline);
            DeviceProfile firewall = aStoredProfile(FIREWALL_IDENTIFIER, 1);
            DeviceProfile passcode = aStoredProfile(PASSCODE_IDENTIFIER, 3);
            when(deviceProfileService.saveProfile(eq(organizationId), eq(FIREWALL_IDENTIFIER), eq("Ulak firewall"),
                    anyString())).thenReturn(firewall);
            when(deviceProfileService.saveProfile(eq(organizationId), eq(PASSCODE_IDENTIFIER),
                    eq("Ulak screen lock and password"), anyString())).thenReturn(passcode);

            // Act: the baseline profiles are saved.
            List<DeviceProfile> storedProfiles = service.saveBaselineProfiles(organizationId);

            // Assert: the stored firewall profile, then the stored passcode profile.
            assertThat(storedProfiles).containsExactly(firewall, passcode);
        }

        @Test
        @DisplayName("The saved payloads are the profiles built from the organization's effective baseline")
        void savedPayloads_comeFromTheEffectiveBaseline() {
            // Arrange: the organization's own baseline turns the firewall off and asks for eight characters.
            DeviceBaselineEntry baseline = new DeviceBaselineEntry(true, false, 900, 8, 7, "15.0", false);
            when(deviceBaselineQueryService.getEffectiveBaseline(organizationId)).thenReturn(baseline);
            when(deviceProfileService.saveProfile(eq(organizationId), eq(FIREWALL_IDENTIFIER), anyString(),
                    anyString())).thenReturn(aStoredProfile(FIREWALL_IDENTIFIER, 2));
            when(deviceProfileService.saveProfile(eq(organizationId), eq(PASSCODE_IDENTIFIER), anyString(),
                    anyString())).thenReturn(aStoredProfile(PASSCODE_IDENTIFIER, 2));

            // Act: the baseline profiles are saved.
            service.saveBaselineProfiles(organizationId);

            // Assert: each saved payload is exactly what the baseline builds.
            ArgumentCaptor<String> firewallPayload = ArgumentCaptor.forClass(String.class);
            verify(deviceProfileService).saveProfile(eq(organizationId), eq(FIREWALL_IDENTIFIER), anyString(),
                    firewallPayload.capture());
            assertThat(firewallPayload.getValue()).isEqualTo(helper.buildFirewallProfile(organizationId, baseline));
            ArgumentCaptor<String> passcodePayload = ArgumentCaptor.forClass(String.class);
            verify(deviceProfileService).saveProfile(eq(organizationId), eq(PASSCODE_IDENTIFIER), anyString(),
                    passcodePayload.capture());
            assertThat(passcodePayload.getValue()).isEqualTo(helper.buildPasscodeProfile(organizationId, baseline));
        }

        @Test
        @DisplayName("An organization without an Apple connection is refused before the passcode profile is saved")
        void noAppleConnection_isRefused() {
            // Arrange: signing the first profile finds no Apple connection.
            when(deviceBaselineQueryService.getEffectiveBaseline(organizationId))
                    .thenReturn(new DeviceBaselineEntry(true, true, 300, 12, 14, "14.0", true));
            when(deviceProfileService.saveProfile(eq(organizationId), eq(FIREWALL_IDENTIFIER), anyString(),
                    anyString())).thenThrow(new NotFoundException(ExceptionDomainAppleError.NOT_APPLE_CONNECTION_FOUND));

            // Act and Assert: the refusal reaches the caller with the Apple connection's code.
            assertThatThrownBy(() -> service.saveBaselineProfiles(organizationId))
                    .isInstanceOf(NotFoundException.class)
                    .extracting("errorCode").isEqualTo("APL_NOT_001");
            // Assert: the passcode profile is never saved.
            verify(deviceProfileService, never()).saveProfile(eq(organizationId), eq(PASSCODE_IDENTIFIER),
                    anyString(), anyString());
        }
    }
}

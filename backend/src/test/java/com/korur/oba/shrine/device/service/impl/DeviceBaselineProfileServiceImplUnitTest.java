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
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.connect.apple.service.AppleConnectionQueryService;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.dto.DeviceBaselineEntry;
import com.korur.oba.shrine.device.entity.DeviceProfile;
import com.korur.oba.shrine.device.helper.DeviceBaselineProfileHelper;
import com.korur.oba.shrine.device.service.DeviceBaselineQueryService;
import com.korur.oba.shrine.device.service.DeviceProfileService;

/**
 * Purpose:
 * Pins how the baseline profiles are stored: built from the effective baseline and the escrow certificate,
 * saved under their fixed identifiers, the escrow profile before the FileVault profile, and nothing saved
 * past a refused signature.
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
    private static final String FILEVAULT_IDENTIFIER = "com.korur.ulak.baseline.filevault";
    private static final String FILEVAULT_ESCROW_IDENTIFIER = "com.korur.ulak.baseline.filevault-escrow";
    // Stands in for the DER of the organization's escrow certificate.
    private static final byte[] ESCROW_CERTIFICATE = "escrow-certificate-der".getBytes(StandardCharsets.UTF_8);

    private final UUID organizationId = UUID.randomUUID();

    @Mock
    private DeviceBaselineQueryService deviceBaselineQueryService;

    @Mock
    private DeviceProfileService deviceProfileService;

    @Mock
    private AppleConnectionQueryService appleConnectionQueryService;

    @Mock
    private LoggingService loggingService;

    private DeviceBaselineProfileHelper helper;

    private DeviceBaselineProfileServiceImpl service;

    @BeforeEach
    void setUp() {
        helper = new DeviceBaselineProfileHelper(loggingService);
        service = new DeviceBaselineProfileServiceImpl(deviceBaselineQueryService, helper,
                appleConnectionQueryService, deviceProfileService, loggingService);
    }

    private DeviceProfile aStoredProfile(String identifier, int version) {
        return DeviceProfile.builder().id(UUID.randomUUID()).organizationId(organizationId).identifier(identifier)
                .version(version).build();
    }

    @Nested
    @DisplayName("Saving the baseline profiles")
    class SaveBaselineProfiles {

        @Test
        @DisplayName("Every profile is saved under its fixed identifier, the escrow profile before the FileVault profile")
        void baseline_savesEveryProfileUnderFixedIdentifiers() {
            // Arrange: the organization follows the defaults, and every profile stores a version.
            DeviceBaselineEntry baseline = new DeviceBaselineEntry(true, true, 300, 12, 14, "14.0", true);
            when(deviceBaselineQueryService.getEffectiveBaseline(organizationId)).thenReturn(baseline);
            when(appleConnectionQueryService.getFileVaultEscrowCertificate(organizationId))
                    .thenReturn(ESCROW_CERTIFICATE);
            DeviceProfile firewall = aStoredProfile(FIREWALL_IDENTIFIER, 1);
            DeviceProfile passcode = aStoredProfile(PASSCODE_IDENTIFIER, 3);
            DeviceProfile fileVaultEscrow = aStoredProfile(FILEVAULT_ESCROW_IDENTIFIER, 1);
            DeviceProfile fileVault = aStoredProfile(FILEVAULT_IDENTIFIER, 2);
            when(deviceProfileService.saveProfile(eq(organizationId), eq(FIREWALL_IDENTIFIER), eq("Ulak firewall"),
                    anyString())).thenReturn(firewall);
            when(deviceProfileService.saveProfile(eq(organizationId), eq(PASSCODE_IDENTIFIER),
                    eq("Ulak screen lock and password"), anyString())).thenReturn(passcode);
            when(deviceProfileService.saveProfile(eq(organizationId), eq(FILEVAULT_ESCROW_IDENTIFIER),
                    eq("Ulak FileVault key escrow"), anyString())).thenReturn(fileVaultEscrow);
            when(deviceProfileService.saveProfile(eq(organizationId), eq(FILEVAULT_IDENTIFIER), eq("Ulak FileVault"),
                    anyString())).thenReturn(fileVault);

            // Act: the baseline profiles are saved.
            List<DeviceProfile> storedProfiles = service.saveBaselineProfiles(organizationId);

            // Assert: firewall, passcode, then the escrow profile before the FileVault profile it serves.
            assertThat(storedProfiles).containsExactly(firewall, passcode, fileVaultEscrow, fileVault);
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
            when(appleConnectionQueryService.getFileVaultEscrowCertificate(organizationId))
                    .thenReturn(ESCROW_CERTIFICATE);
            when(deviceProfileService.saveProfile(eq(organizationId), eq(FILEVAULT_ESCROW_IDENTIFIER), anyString(),
                    anyString())).thenReturn(aStoredProfile(FILEVAULT_ESCROW_IDENTIFIER, 1));
            when(deviceProfileService.saveProfile(eq(organizationId), eq(FILEVAULT_IDENTIFIER), anyString(),
                    anyString())).thenReturn(aStoredProfile(FILEVAULT_IDENTIFIER, 1));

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
        @DisplayName("A baseline without FileVault saves the stripped FileVault profile and keeps the escrow profile")
        void fileVaultNotRequired_keepsTheEscrowProfile() {
            // Arrange: the organization's own baseline does not require FileVault.
            DeviceBaselineEntry baseline = new DeviceBaselineEntry(false, true, 300, 12, 14, "14.0", false);
            when(deviceBaselineQueryService.getEffectiveBaseline(organizationId)).thenReturn(baseline);
            when(appleConnectionQueryService.getFileVaultEscrowCertificate(organizationId))
                    .thenReturn(ESCROW_CERTIFICATE);
            when(deviceProfileService.saveProfile(eq(organizationId), anyString(), anyString(), anyString()))
                    .thenReturn(aStoredProfile(FILEVAULT_IDENTIFIER, 1));

            // Act: the baseline profiles are saved.
            service.saveBaselineProfiles(organizationId);

            // Assert: the FileVault profile is the stripped one, and the escrow profile is the full one.
            ArgumentCaptor<String> fileVaultPayload = ArgumentCaptor.forClass(String.class);
            verify(deviceProfileService).saveProfile(eq(organizationId), eq(FILEVAULT_IDENTIFIER), anyString(),
                    fileVaultPayload.capture());
            assertThat(fileVaultPayload.getValue()).isEqualTo(helper.buildFileVaultProfile(organizationId, baseline))
                    .doesNotContain("com.apple.MCX.FileVault2");
            ArgumentCaptor<String> escrowPayload = ArgumentCaptor.forClass(String.class);
            verify(deviceProfileService).saveProfile(eq(organizationId), eq(FILEVAULT_ESCROW_IDENTIFIER),
                    anyString(), escrowPayload.capture());
            assertThat(escrowPayload.getValue())
                    .isEqualTo(helper.buildFileVaultEscrowProfile(organizationId, ESCROW_CERTIFICATE))
                    .contains("com.apple.security.FDERecoveryKeyEscrow");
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

package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.service.AppleConnectionQueryService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DeviceBaselineProfileConstant;
import com.korur.oba.shrine.device.constant.DeviceConstant;
import com.korur.oba.shrine.device.constant.service.DeviceBaselineProfileServiceLogConstant;
import com.korur.oba.shrine.device.dto.DeviceBaselineEntry;
import com.korur.oba.shrine.device.entity.DeviceProfile;
import com.korur.oba.shrine.device.helper.DeviceBaselineProfileHelper;
import com.korur.oba.shrine.device.service.DeviceBaselineProfileService;
import com.korur.oba.shrine.device.service.DeviceBaselineQueryService;
import com.korur.oba.shrine.device.service.DeviceProfileService;

/**
 * Purpose:
 * Stores the profiles that enforce the device baseline; see {@link DeviceBaselineProfileService}.
 *
 * Bigger picture:
 * The content comes from {@link DeviceBaselineProfileHelper}; versioning and signing from
 * {@link DeviceProfileService}, which alone reaches the profile signer.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@Service
@RequiredArgsConstructor
public class DeviceBaselineProfileServiceImpl implements DeviceBaselineProfileService {

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceBaselineProfileServiceImpl.class);

    // Reads the organization's own baseline, or the defaults.
    private final DeviceBaselineQueryService deviceBaselineQueryService;

    // Builds the profile content from the baseline.
    private final DeviceBaselineProfileHelper deviceBaselineProfileHelper;

    // Reads the organization's FileVault escrow certificate for the escrow profile.
    private final AppleConnectionQueryService appleConnectionQueryService;

    // Versions, signs and stores each profile.
    private final DeviceProfileService deviceProfileService;

    // Records the start and the stored versions.
    private final LoggingService loggingService;

    @Override
    @Transactional
    public List<DeviceProfile> saveBaselineProfiles(UUID organizationId) {
        // Record what was asked; the profile content is never logged.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceBaselineProfileServiceLogConstant.BASELINE_PROFILES_SAVING);
        // The organization's own baseline, or the defaults when it never set one.
        DeviceBaselineEntry baseline = deviceBaselineQueryService.getEffectiveBaseline(organizationId);
        // The firewall on in stealth mode, or no enforcement when the baseline turns it off.
        String firewallProfile = deviceBaselineProfileHelper.buildFirewallProfile(organizationId, baseline);
        // The screen lock after the baseline's idle time and its minimum password length.
        String passcodeProfile = deviceBaselineProfileHelper.buildPasscodeProfile(organizationId, baseline);
        // Store the firewall profile; an unchanged payload keeps its version, so only a change reaches the Macs.
        DeviceProfile storedFirewallProfile = deviceProfileService.saveProfile(organizationId,
                DeviceConstant.BASELINE_FIREWALL_PROFILE_IDENTIFIER,
                DeviceBaselineProfileConstant.FIREWALL_PROFILE_DISPLAY_NAME, firewallProfile);
        // Store the passcode profile the same way.
        DeviceProfile storedPasscodeProfile = deviceProfileService.saveProfile(organizationId,
                DeviceConstant.BASELINE_PASSCODE_PROFILE_IDENTIFIER,
                DeviceBaselineProfileConstant.PASSCODE_PROFILE_DISPLAY_NAME, passcodeProfile);
        // The certificate every Mac of the organization encrypts its FileVault recovery key to.
        byte[] escrowCertificate = appleConnectionQueryService.getFileVaultEscrowCertificate(organizationId);
        // The escrow profile, which no baseline strips.
        String fileVaultEscrowProfile = deviceBaselineProfileHelper.buildFileVaultEscrowProfile(organizationId,
                escrowCertificate);
        // FileVault on at the next login, or no enforcement when the baseline does not require it.
        String fileVaultProfile = deviceBaselineProfileHelper.buildFileVaultProfile(organizationId, baseline);
        // Store the escrow profile, then the FileVault profile, the same way.
        DeviceProfile storedFileVaultEscrowProfile = deviceProfileService.saveProfile(organizationId,
                DeviceConstant.BASELINE_FILEVAULT_ESCROW_PROFILE_IDENTIFIER,
                DeviceBaselineProfileConstant.FILEVAULT_ESCROW_PROFILE_DISPLAY_NAME, fileVaultEscrowProfile);
        DeviceProfile storedFileVaultProfile = deviceProfileService.saveProfile(organizationId,
                DeviceConstant.BASELINE_FILEVAULT_PROFILE_IDENTIFIER,
                DeviceBaselineProfileConstant.FILEVAULT_PROFILE_DISPLAY_NAME, fileVaultProfile);
        // Record the versions the organization now has.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceBaselineProfileServiceLogConstant.BASELINE_PROFILES_SAVED, storedFirewallProfile.getVersion(),
                storedPasscodeProfile.getVersion(), storedFileVaultEscrowProfile.getVersion(),
                storedFileVaultProfile.getVersion());
        return List.of(storedFirewallProfile, storedPasscodeProfile, storedFileVaultEscrowProfile,
                storedFileVaultProfile);
    }
}

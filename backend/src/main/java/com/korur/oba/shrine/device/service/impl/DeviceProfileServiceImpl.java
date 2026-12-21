package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;
import org.apache.commons.codec.digest.DigestUtils;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.service.AppleConnectionQueryService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.service.DeviceProfileServiceLogConstant;
import com.korur.oba.shrine.device.entity.DeviceProfile;
import com.korur.oba.shrine.device.repository.DeviceProfileRepository;
import com.korur.oba.shrine.device.service.DeviceProfileService;

/**
 * Purpose:
 * Stores, versions and signs the organization's device profiles; see {@link DeviceProfileService}.
 * Signing goes through the Apple connection domain, which alone holds the signer key.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@Service
@RequiredArgsConstructor
public class DeviceProfileServiceImpl implements DeviceProfileService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceProfileServiceImpl.class);

    private final DeviceProfileRepository deviceProfileRepository;
    private final AppleConnectionQueryService appleConnectionQueryService;
    private final LoggingService loggingService;

    @Override
    @Transactional
    public DeviceProfile saveProfile(UUID organizationId, String identifier, String displayName,
            String payloadPlist) {
        // Record what was asked by its identifier; the profile content is never logged.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceProfileServiceLogConstant.PROFILE_SAVING,
                identifier);
        // The hash of the payload tells whether the content changed since the last save.
        byte[] payloadBytes = payloadPlist.getBytes(StandardCharsets.UTF_8);
        String payloadSha256 = DigestUtils.sha256Hex(payloadBytes);
        // Read the profile already stored under the identifier, if any.
        Optional<DeviceProfile> storedProfile =
                deviceProfileRepository.findByOrganizationIdAndIdentifier(organizationId, identifier);
        // Sign and store a new version only when the name or payload changed, so the Macs are not sent what
        // they already run.
        DeviceProfile savedProfile = storeNewVersionWhenChanged(storedProfile, organizationId, identifier,
                displayName, payloadPlist, payloadBytes, payloadSha256);
        // Record the version the organization now has.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceProfileServiceLogConstant.PROFILE_SAVE_FINISHED,
                savedProfile.getId(), savedProfile.getVersion());
        return savedProfile;
    }

    /**
     * Keeps a profile with the same name and payload as it is; otherwise signs the payload once, so queueing
     * to many Macs never touches the signer key again, and stores it as version 1 or one version higher.
     */
    private DeviceProfile storeNewVersionWhenChanged(Optional<DeviceProfile> storedProfile, UUID organizationId,
            String identifier, String displayName, String payloadPlist, byte[] payloadBytes, String payloadSha256) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceProfileServiceLogConstant.STEP_STARTING,
                "storeNewVersionWhenChanged");
        DeviceProfile savedProfile;
        // The same name and payload saved again keep their version and signature, and nothing is written.
        if (storedProfile.isPresent() && storedProfile.get().getPayloadSha256().equals(payloadSha256)
                && storedProfile.get().getDisplayName().equals(displayName)) {
            savedProfile = storedProfile.get();
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceProfileServiceLogConstant.PROFILE_UNCHANGED,
                    savedProfile.getId(), savedProfile.getVersion());
        } else {
            byte[] signedProfile = appleConnectionQueryService.signProfile(organizationId, payloadBytes);
            DeviceProfile profile;
            // A stored profile is raised by one version; a new identifier starts at version 1.
            if (storedProfile.isPresent()) {
                profile = storedProfile.get();
                profile.setVersion(profile.getVersion() + 1);
            } else {
                profile = DeviceProfile.builder().organizationId(organizationId).identifier(identifier).version(1)
                        .build();
            }
            profile.setDisplayName(displayName);
            profile.setPayloadPlist(payloadPlist);
            profile.setPayloadSha256(payloadSha256);
            profile.setSignedProfileBase64(Base64.getEncoder().encodeToString(signedProfile));
            savedProfile = deviceProfileRepository.save(profile);
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DeviceProfileServiceLogConstant.PROFILE_SAVED,
                    savedProfile.getId(), identifier, savedProfile.getVersion());
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceProfileServiceLogConstant.STEP_FINISHED,
                "storeNewVersionWhenChanged");
        return savedProfile;
    }
}

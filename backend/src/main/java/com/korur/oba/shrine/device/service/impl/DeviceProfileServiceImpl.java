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
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceProfileServiceLogConstant.PROFILE_SAVING,
                identifier);
        byte[] payloadBytes = payloadPlist.getBytes(StandardCharsets.UTF_8);
        String payloadSha256 = DigestUtils.sha256Hex(payloadBytes);
        Optional<DeviceProfile> storedProfile =
                deviceProfileRepository.findByOrganizationIdAndIdentifier(organizationId, identifier);
        // The same content saved again keeps its version, so the Macs are not sent what they already run.
        if (isUnchanged(storedProfile, displayName, payloadSha256)) {
            DeviceProfile unchangedProfile = storedProfile.get();
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceProfileServiceLogConstant.PROFILE_UNCHANGED,
                    unchangedProfile.getId(), unchangedProfile.getVersion());
            return unchangedProfile;
        }
        // Sign once here, so queueing to many Macs never touches the signer key again.
        byte[] signedProfile = appleConnectionQueryService.signProfile(organizationId, payloadBytes);
        DeviceProfile profile = buildNextVersion(storedProfile, organizationId, identifier);
        profile.setDisplayName(displayName);
        profile.setPayloadPlist(payloadPlist);
        profile.setPayloadSha256(payloadSha256);
        profile.setSignedProfileBase64(Base64.getEncoder().encodeToString(signedProfile));
        DeviceProfile savedProfile = deviceProfileRepository.save(profile);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DeviceProfileServiceLogConstant.PROFILE_SAVED,
                savedProfile.getId(), identifier, savedProfile.getVersion());
        return savedProfile;
    }

    /** True when a stored profile has the same name and payload, so saving it again changes nothing. */
    private boolean isUnchanged(Optional<DeviceProfile> storedProfile, String displayName, String payloadSha256) {
        if (storedProfile.isEmpty()) {
            return false;
        }
        DeviceProfile profile = storedProfile.get();
        return profile.getPayloadSha256().equals(payloadSha256) && profile.getDisplayName().equals(displayName);
    }

    /** The stored profile raised by one version, or a new profile at version 1. */
    private DeviceProfile buildNextVersion(Optional<DeviceProfile> storedProfile, UUID organizationId,
            String identifier) {
        if (storedProfile.isPresent()) {
            DeviceProfile profile = storedProfile.get();
            profile.setVersion(profile.getVersion() + 1);
            return profile;
        }
        return DeviceProfile.builder()
                .organizationId(organizationId)
                .identifier(identifier)
                .version(1)
                .build();
    }
}

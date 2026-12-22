package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import com.dd.plist.NSDictionary;
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DevicePackageConstant;
import com.korur.oba.shrine.device.constant.service.DevicePackageServiceLogConstant;
import com.korur.oba.shrine.device.dto.DevicePackageDefinition;
import com.korur.oba.shrine.device.entity.DeviceCommand;
import com.korur.oba.shrine.device.entity.DevicePackage;
import com.korur.oba.shrine.device.entity.DevicePackageInstall;
import com.korur.oba.shrine.device.enums.DeviceCommandRequestType;
import com.korur.oba.shrine.device.helper.DevicePackageHelper;
import com.korur.oba.shrine.device.repository.DevicePackageInstallRepository;
import com.korur.oba.shrine.device.repository.DevicePackageRepository;
import com.korur.oba.shrine.device.service.DeviceCommandService;
import com.korur.oba.shrine.device.service.DevicePackageService;
import com.korur.oba.shrine.device.validator.DevicePackageValidator;

/**
 * Purpose:
 * Stores the organization's device packages with their manifests and installs them on its Macs; see
 * {@link DevicePackageService}.
 *
 * Bigger picture:
 * Every command goes through {@link DeviceCommandService}, which takes the device-row lock first, so the
 * device's row for a package is written under that lock.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@Service
@RequiredArgsConstructor
public class DevicePackageServiceImpl implements DevicePackageService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DevicePackageServiceImpl.class);

    private final DevicePackageRepository devicePackageRepository;
    private final DevicePackageInstallRepository devicePackageInstallRepository;
    private final DeviceCommandService deviceCommandService;
    private final DevicePackageValidator devicePackageValidator;
    private final DevicePackageHelper devicePackageHelper;
    private final LoggingService loggingService;

    @Override
    @Transactional
    public DevicePackage savePackage(UUID organizationId, DevicePackageDefinition definition) {
        // Record which app and version are registered; the manifest is never logged.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DevicePackageServiceLogConstant.PACKAGE_SAVING,
                definition.identifier(), definition.bundleVersion());
        // Read the package already stored for the app, if any.
        Optional<DevicePackage> storedPackage =
                devicePackageRepository.findByOrganizationIdAndIdentifier(organizationId, definition.identifier());
        // A stored package takes the new file; a new app starts its own row.
        DevicePackage devicePackage = buildPackageToStore(storedPackage, organizationId, definition);
        // The stored manifest is the one every Mac receives, built from the file just registered.
        devicePackage.setManifestPlist(devicePackageHelper.buildManifest(devicePackage).toXMLPropertyList());
        DevicePackage savedPackage = devicePackageRepository.save(devicePackage);
        // Record the stored file by its hash, so a later install can be traced to it.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DevicePackageServiceLogConstant.PACKAGE_SAVED,
                savedPackage.getId(), savedPackage.getIdentifier(), savedPackage.getBundleVersion(),
                savedPackage.getPackageSha256());
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DevicePackageServiceLogConstant.PACKAGE_SAVE_FINISHED,
                savedPackage.getId());
        return savedPackage;
    }

    @Override
    @Transactional
    public DeviceCommand installPackage(UUID organizationId, UUID deviceId, UUID packageId) {
        // Record which package is asked for on which Mac.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DevicePackageServiceLogConstant.PACKAGE_INSTALLING,
                deviceId, packageId);
        // Only a package of the organization can be installed.
        DevicePackage devicePackage = devicePackageValidator.ensurePackageExists(organizationId, packageId);
        // The Mac receives the manifest and downloads and checks the package itself.
        NSDictionary command = buildInstallCommand(devicePackage);
        // Queueing locks the device row, so the device's row for the package is written under the same lock.
        DeviceCommand queuedCommand = deviceCommandService.enqueue(organizationId, deviceId,
                DeviceCommandRequestType.INSTALL_ENTERPRISE_APPLICATION, command.toXMLPropertyList());
        // The device's row for the package now names this command, which records the Mac's answer.
        DevicePackageInstall install = recordInstall(organizationId, deviceId, devicePackage, queuedCommand.getId());
        // Record the queued command and the file it installs.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DevicePackageServiceLogConstant.PACKAGE_COMMAND_QUEUED,
                deviceId, packageId, queuedCommand.getId(), install.getPackageSha256());
        return queuedCommand;
    }

    /** The package row to store: the stored one for the app or a new one, holding the registered file. */
    private DevicePackage buildPackageToStore(Optional<DevicePackage> storedPackage, UUID organizationId,
            DevicePackageDefinition definition) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DevicePackageServiceLogConstant.STEP_STARTING,
                "buildPackageToStore");
        DevicePackage devicePackage;
        // A stored package keeps its id, so the devices' rows keep pointing at it; a new app starts a row.
        if (storedPackage.isPresent()) {
            devicePackage = storedPackage.get();
        } else {
            devicePackage = DevicePackage.builder()
                    .organizationId(organizationId)
                    .identifier(definition.identifier())
                    .build();
        }
        devicePackage.setDisplayName(definition.displayName());
        devicePackage.setBundleVersion(definition.bundleVersion());
        devicePackage.setPackageUrl(definition.packageUrl());
        devicePackage.setPackageSha256(definition.packageSha256());
        devicePackage.setPackageSizeBytes(definition.packageSizeBytes());
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DevicePackageServiceLogConstant.STEP_FINISHED,
                "buildPackageToStore");
        return devicePackage;
    }

    /** The InstallEnterpriseApplication dictionary, carrying the package's manifest inline. */
    private NSDictionary buildInstallCommand(DevicePackage devicePackage) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DevicePackageServiceLogConstant.STEP_STARTING,
                "buildInstallCommand");
        NSDictionary command = new NSDictionary();
        command.put(DevicePackageConstant.KEY_REQUEST_TYPE,
                DevicePackageConstant.REQUEST_TYPE_INSTALL_ENTERPRISE_APPLICATION);
        command.put(DevicePackageConstant.KEY_MANIFEST, devicePackageHelper.buildManifest(devicePackage));
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DevicePackageServiceLogConstant.STEP_FINISHED,
                "buildInstallCommand");
        return command;
    }

    /**
     * Points the device's one row for the package at the queued command and the hash it sends, and stores
     * it; the first install of the package on the device starts the row.
     */
    private DevicePackageInstall recordInstall(UUID organizationId, UUID deviceId, DevicePackage devicePackage,
            UUID commandId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DevicePackageServiceLogConstant.STEP_STARTING,
                "recordInstall");
        Optional<DevicePackageInstall> storedInstall = devicePackageInstallRepository
                .findByDeviceIdAndPackageIdAndOrganizationId(deviceId, devicePackage.getId(), organizationId);
        DevicePackageInstall install;
        // A stored row moves to the new command; a first install starts the row.
        if (storedInstall.isPresent()) {
            install = storedInstall.get();
        } else {
            install = DevicePackageInstall.builder()
                    .organizationId(organizationId)
                    .deviceId(deviceId)
                    .packageId(devicePackage.getId())
                    .build();
        }
        install.setPackageSha256(devicePackage.getPackageSha256());
        install.setLastCommandId(commandId);
        devicePackageInstallRepository.save(install);
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DevicePackageServiceLogConstant.STEP_FINISHED,
                "recordInstall");
        return install;
    }
}

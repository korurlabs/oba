package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import com.dd.plist.NSDictionary;
import com.dd.plist.NSObject;
import com.dd.plist.PropertyListFormatException;
import com.dd.plist.XMLPropertyListParser;
import lombok.RequiredArgsConstructor;
import org.xml.sax.SAXException;

// 3. Java SDK
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import javax.xml.parsers.ParserConfigurationException;

// 4. Internal
import com.korur.oba.dojo.audit.mapper.AuditLogMapper;
import com.korur.oba.dojo.audit.service.AuditService;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DevicePackageConstant;
import com.korur.oba.shrine.device.constant.service.DevicePackageServiceLogConstant;
import com.korur.oba.shrine.device.dto.DevicePackageDefinition;
import com.korur.oba.shrine.device.dto.request.CompanyPortalPackageUpdateRequest;
import com.korur.oba.shrine.device.dto.response.DevicePackageResponse;
import com.korur.oba.shrine.device.entity.DeviceCommand;
import com.korur.oba.shrine.device.entity.DevicePackage;
import com.korur.oba.shrine.device.entity.DevicePackageInstall;
import com.korur.oba.shrine.device.enums.DeviceCommandRequestType;
import com.korur.oba.shrine.device.enums.DeviceEnrollmentStatus;
import com.korur.oba.shrine.device.exception.ExceptionDomainDeviceError;
import com.korur.oba.shrine.device.helper.DevicePackageHelper;
import com.korur.oba.shrine.device.mapper.DevicePackageMapper;
import com.korur.oba.shrine.device.repository.DevicePackageInstallRepository;
import com.korur.oba.shrine.device.repository.DevicePackageRepository;
import com.korur.oba.shrine.device.service.DeviceCommandService;
import com.korur.oba.shrine.device.service.DevicePackageService;
import com.korur.oba.shrine.device.validator.DevicePackageValidator;
import com.korur.oba.shrine.device.validator.DeviceValidator;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Stores the organization's device packages with their manifests and installs them on its Macs; see
 * {@link DevicePackageService}.
 *
 * Bigger picture:
 * Every command goes through {@link DeviceCommandService}, which takes the device-row lock first, so the
 * device's row for a package is written under that lock. The rollout takes the same lock before it reads
 * that row, so two runs never queue one file twice for one Mac.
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
    private final DeviceValidator deviceValidator;
    private final DevicePackageHelper devicePackageHelper;
    private final DevicePackageMapper devicePackageMapper;
    private final AuditService auditService;
    private final AuditLogMapper auditLogMapper;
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
        // The manifest stored when the package was saved is what the Mac gets; a damaged one fails the install.
        NSDictionary storedManifest = readStoredManifest(devicePackage);
        // The Mac receives the stored manifest and downloads and checks the package itself.
        NSDictionary command = buildInstallCommand(storedManifest);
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

    @Override
    @Transactional
    public boolean installMissingPackage(UUID organizationId, UUID deviceId, UUID packageId) {
        // Record which package the rollout asks for on which Mac.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DevicePackageServiceLogConstant.MISSING_INSTALLING,
                deviceId, packageId);
        // Lock the device first, so two runs that listed the same Mac never both queue its file.
        deviceValidator.ensureDeviceExistsForUpdate(organizationId, deviceId);
        // Only a package of the organization can be installed; its current file is the one the Mac needs.
        DevicePackage devicePackage = devicePackageValidator.ensurePackageExists(organizationId, packageId);
        // Under the lock, the file another run already queued for the Mac's current enrollment is visible.
        boolean alreadySent = devicePackageInstallRepository.existsSentToCurrentEnrollment(deviceId, packageId,
                organizationId, devicePackage.getPackageSha256(), DeviceEnrollmentStatus.ACTIVE);
        // A Mac already sent the current file is skipped; any other Mac gets the install now.
        boolean queued = queueUnlessSent(alreadySent, organizationId, deviceId, packageId);
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DevicePackageServiceLogConstant.MISSING_INSTALLED,
                deviceId, packageId, queued);
        return queued;
    }

    @Override
    @Transactional
    public DevicePackageResponse saveCompanyPortal(User actor, UUID organizationId,
            CompanyPortalPackageUpdateRequest request) {
        // Record which version is registered; the caller is on every line of the request already.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DevicePackageServiceLogConstant.COMPANY_PORTAL_SAVING,
                request.bundleVersion());
        // Serialise the registrations of Company Portal, so parallel requests cannot both insert the first row
        // or both audit the same old file as replaced.
        devicePackageRepository.lockPackage(String.format(DevicePackageConstant.PACKAGE_LOCK_KEY, organizationId,
                DevicePackageConstant.COMPANY_PORTAL_IDENTIFIER));
        // The file registered before, if any, is what the audit row shows as replaced.
        Optional<DevicePackage> storedPackage = devicePackageRepository.findByOrganizationIdAndIdentifier(
                organizationId, DevicePackageConstant.COMPANY_PORTAL_IDENTIFIER);
        Map<String, Object> valuesBefore = buildValuesBefore(storedPackage);
        // Company Portal is stored under its fixed bundle identifier and name, with the manifest the Macs receive.
        DevicePackageDefinition definition = devicePackageMapper.toCompanyPortalDefinition(request);
        DevicePackage savedPackage = savePackage(organizationId, definition);
        // One audit row for the change, committed with it, because the file reaches every Mac of the organization.
        auditService.logInCurrentTransaction(auditLogMapper.toRequest(organizationId, actor.getId(),
                DevicePackageConstant.AUDIT_ACTION_PACKAGE_SAVED, DevicePackageConstant.AUDIT_ENTITY_TYPE,
                savedPackage.getId(), valuesBefore, devicePackageMapper.toAuditValues(savedPackage)));
        // Record the registered version.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DevicePackageServiceLogConstant.COMPANY_PORTAL_SAVED,
                savedPackage.getId(), savedPackage.getBundleVersion());
        return devicePackageMapper.toResponse(savedPackage);
    }

    /**
     * Queues the install unless the Mac was already sent the current file; true when it was queued. The
     * install joins this transaction, so it is queued under the device lock taken before the check.
     */
    private boolean queueUnlessSent(boolean alreadySent, UUID organizationId, UUID deviceId, UUID packageId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DevicePackageServiceLogConstant.STEP_STARTING,
                "queueUnlessSent");
        boolean queued;
        // A Mac already sent the current file keeps its one command, so the Mac never installs the file twice.
        if (alreadySent) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DevicePackageServiceLogConstant.MISSING_ALREADY_SENT,
                    deviceId, packageId);
            queued = false;
        } else {
            // Any other Mac is sent the current file.
            installPackage(organizationId, deviceId, packageId);
            queued = true;
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DevicePackageServiceLogConstant.STEP_FINISHED,
                "queueUnlessSent");
        return queued;
    }

    /** The audit values of the file registered before; none for a first registration. */
    private Map<String, Object> buildValuesBefore(Optional<DevicePackage> storedPackage) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DevicePackageServiceLogConstant.STEP_STARTING,
                "buildValuesBefore");
        Map<String, Object> valuesBefore;
        // A later registration shows the file it replaces; a first one replaces nothing and has no old values.
        if (storedPackage.isPresent()) {
            valuesBefore = devicePackageMapper.toAuditValues(storedPackage.get());
        } else {
            valuesBefore = null;
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DevicePackageServiceLogConstant.STEP_FINISHED,
                "buildValuesBefore");
        return valuesBefore;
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

    /**
     * The InstallEnterpriseApplication dictionary, carrying the stored manifest inline. It is sent as stored,
     * never built again, so the package row always shows what a Mac received.
     */
    private NSDictionary buildInstallCommand(NSDictionary storedManifest) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DevicePackageServiceLogConstant.STEP_STARTING,
                "buildInstallCommand");
        NSDictionary command = new NSDictionary();
        command.put(DevicePackageConstant.KEY_REQUEST_TYPE,
                DevicePackageConstant.REQUEST_TYPE_INSTALL_ENTERPRISE_APPLICATION);
        command.put(DevicePackageConstant.KEY_MANIFEST, storedManifest);
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DevicePackageServiceLogConstant.STEP_FINISHED,
                "buildInstallCommand");
        return command;
    }

    /**
     * The stored manifest as a dictionary. Ulak wrote it when the package was saved, so a manifest that does
     * not read back is a damaged row: the install fails with a server error instead of sending the Mac
     * anything else.
     */
    private NSDictionary readStoredManifest(DevicePackage devicePackage) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DevicePackageServiceLogConstant.STEP_STARTING,
                "readStoredManifest");
        NSObject manifest;
        try {
            manifest = XMLPropertyListParser.parse(
                    devicePackage.getManifestPlist().getBytes(StandardCharsets.UTF_8));
        } catch (ParserConfigurationException | SAXException | PropertyListFormatException | IOException e) {
            loggingService.error(LOG_PREFIX, LogLayer.SERVICE, DevicePackageServiceLogConstant.MANIFEST_UNREADABLE,
                    e, devicePackage.getId());
            throw new InternalServerErrorException(ExceptionDomainDeviceError.INT_DEVICE_PACKAGE_MANIFEST_UNREADABLE);
        }
        // A manifest is one dictionary; any other top-level value cannot be sent as the command's Manifest.
        if (!(manifest instanceof NSDictionary storedManifest)) {
            loggingService.error(LOG_PREFIX, LogLayer.SERVICE,
                    DevicePackageServiceLogConstant.MANIFEST_NOT_DICTIONARY, devicePackage.getId());
            throw new InternalServerErrorException(ExceptionDomainDeviceError.INT_DEVICE_PACKAGE_MANIFEST_UNREADABLE);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DevicePackageServiceLogConstant.STEP_FINISHED,
                "readStoredManifest");
        return storedManifest;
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

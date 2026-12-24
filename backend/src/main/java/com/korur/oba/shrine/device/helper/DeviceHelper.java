package com.korur.oba.shrine.device.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK

// 4. Internal
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DeviceInventoryConstant;
import com.korur.oba.shrine.device.constant.helper.DeviceHelperLogConstant;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceInventory;

/**
 * Purpose:
 * Works out the values of a device that several parts of the device domain show the same way.
 *
 * Bigger picture:
 * The OWNER emails of a lock, an erase and a FileVault key reveal all name the Mac. Taking that name from
 * one place keeps every email naming the same Mac the same way. The device page and the device list flag an
 * encrypted Mac without an escrowed key by the same rule.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@Component
@RequiredArgsConstructor
public class DeviceHelper {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceHelper.class);

    private final LoggingService loggingService;

    /**
     * Purpose:
     * Selects the name a person sees for a Mac: the name it reported, or its serial when it never reported one.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param device the device
     * @return the reported name, or the serial number when the Mac has no name
     */
    public String selectDisplayName(Device device) {
        String displayName = device.getName();
        // A Mac that never reported a name is named by its serial, so the reader still knows which Mac it is.
        if (displayName == null) {
            displayName = device.getSerialNumber();
        }
        return displayName;
    }

    /**
     * Purpose:
     * Tells whether a Mac's disk is encrypted while Ulak holds no recovery key for it.
     *
     * Bigger picture:
     * Ulak escrows only a key FileVault creates after the escrow profile is installed, so a Mac encrypted before
     * enrollment keeps a key nobody can read through Ulak. An admin then has the Mac re-encrypted or has its user
     * escrow a new key. A Mac with FileVault off has no key to hold yet.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param securityInfo        the Mac's last SecurityInfo answer, or null when it has not answered yet
     * @param recoveryKeyEscrowed whether Ulak holds the Mac's current recovery key
     * @return true when FileVault is on and no key is escrowed, false when FileVault is off or the key is
     *         escrowed, null when the Mac has not reported FileVault as a boolean
     */
    public Boolean isFileVaultKeyMissing(DeviceInventory securityInfo, boolean recoveryKeyEscrowed) {
        // Record what is judged; the SecurityInfo answer itself is not logged.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceHelperLogConstant.FILEVAULT_KEY_MISSING_JUDGING,
                recoveryKeyEscrowed);
        // Whether the disk is encrypted, as far as the Mac reported it.
        Boolean fileVaultEnabled = readFileVaultEnabled(securityInfo);
        // Only an encrypted disk has a recovery key Ulak must hold.
        Boolean fileVaultKeyMissing = judgeFileVaultKeyMissing(fileVaultEnabled, recoveryKeyEscrowed);
        // Record the outcome of the judgement.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceHelperLogConstant.FILEVAULT_KEY_MISSING_JUDGED,
                fileVaultKeyMissing);
        return fileVaultKeyMissing;
    }

    /**
     * Purpose:
     * Reads whether FileVault is on from a Mac's SecurityInfo answer.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param securityInfo the Mac's last SecurityInfo answer, or null when it has not answered yet
     * @return whether FileVault is on, or null when the Mac has not reported it as a boolean
     */
    private Boolean readFileVaultEnabled(DeviceInventory securityInfo) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceHelperLogConstant.STEP_STARTING,
                "readFileVaultEnabled");
        Boolean fileVaultEnabled = null;
        // A Mac that has not answered has not told whether its disk is encrypted, and the inventory also keeps
        // numbers and short text for a field, so only a boolean answer counts.
        if (securityInfo != null
                && securityInfo.getData().get(DeviceInventoryConstant.FIELD_FILEVAULT_ENABLED)
                        instanceof Boolean reportedValue) {
            fileVaultEnabled = reportedValue;
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceHelperLogConstant.STEP_FINISHED,
                "readFileVaultEnabled");
        return fileVaultEnabled;
    }

    /**
     * Purpose:
     * Judges whether an encrypted disk lacks a recovery key in Ulak.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param fileVaultEnabled    whether FileVault is on, or null when not reported
     * @param recoveryKeyEscrowed whether Ulak holds the Mac's current recovery key
     * @return true when FileVault is on without a key, false when it is off or the key is held, null when unknown
     */
    private Boolean judgeFileVaultKeyMissing(Boolean fileVaultEnabled, boolean recoveryKeyEscrowed) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceHelperLogConstant.STEP_STARTING,
                "judgeFileVaultKeyMissing");
        Boolean fileVaultKeyMissing = null;
        // An unreported FileVault state stays unknown; a disk without encryption has no key to hold.
        if (fileVaultEnabled != null) {
            fileVaultKeyMissing = fileVaultEnabled && !recoveryKeyEscrowed;
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, DeviceHelperLogConstant.STEP_FINISHED,
                "judgeFileVaultKeyMissing");
        return fileVaultKeyMissing;
    }
}

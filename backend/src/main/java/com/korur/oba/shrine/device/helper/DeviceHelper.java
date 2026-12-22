package com.korur.oba.shrine.device.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import com.dd.plist.NSDictionary;

// 3. Java SDK

// 4. Internal
import com.korur.oba.shrine.device.constant.DeviceProfileConstant;
import com.korur.oba.shrine.device.entity.Device;

/**
 * Purpose:
 * Works out the values of a device that several parts of the device domain show the same way.
 *
 * Bigger picture:
 * The OWNER emails of a lock, an erase and a FileVault key reveal all name the Mac. Taking that name from
 * one place keeps every email naming the same Mac the same way. Removing a profile and retiring a Mac
 * both send a RemoveProfile, built here so the Mac receives the same command from both.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@Component
public class DeviceHelper {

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
     * Builds the RemoveProfile command for the profile the Mac finds by its PayloadIdentifier.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param profileIdentifier the PayloadIdentifier of the profile to remove
     * @return the Command dictionary as an XML property list
     */
    public String buildRemoveProfile(String profileIdentifier) {
        // The Mac reads the kind of command and the profile it acts on.
        NSDictionary command = new NSDictionary();
        command.put(DeviceProfileConstant.KEY_REQUEST_TYPE, DeviceProfileConstant.REQUEST_TYPE_REMOVE_PROFILE);
        command.put(DeviceProfileConstant.KEY_IDENTIFIER, profileIdentifier);
        return command.toXMLPropertyList();
    }
}

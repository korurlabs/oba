package com.korur.oba.shrine.device.dto;

// 2. Third-party
import lombok.Builder;

// 3. Java SDK
import java.time.Instant;

// 4. Internal
import com.korur.oba.shrine.device.entity.DeviceProfile;
import com.korur.oba.shrine.device.entity.DeviceProfileInstall;
import com.korur.oba.shrine.device.enums.DeviceProfileState;

/**
 * Purpose:
 * Where one device profile of the organization stands on one Mac, as the comparison of its latest
 * ProfileList answer with the organization's profiles found it.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 * @param profile    the device profile the Mac is expected to have
 * @param install    the Mac's install record of the profile; null when Ulak never queued it for the Mac
 * @param state      whether the Mac has the profile's current version
 * @param reportedAt when Ulak read the Mac's latest ProfileList answer; null when it never answered one
 */
@Builder
public record DeviceProfileStatusEntry(DeviceProfile profile, DeviceProfileInstall install, DeviceProfileState state,
                                       Instant reportedAt) {
}

package com.korur.oba.connect.apple.abm.dto.api;

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK
import java.util.List;

/**
 * The body of POST /profile: an enrollment profile Setup Assistant applies to a Mac of the list. A
 * value left null is not sent, so Apple's default applies.
 *
 * @param profileName           the name shown in Setup Assistant, at most 125 characters
 * @param url                   the enrollment URL the Mac fetches its MDM profile from
 * @param isSupervised          whether the Mac is supervised
 * @param isMandatory           whether the user cannot skip enrollment
 * @param isMdmRemovable        whether the user may remove the MDM profile; false needs supervision
 * @param awaitDeviceConfigured whether Setup Assistant waits for DeviceConfigured
 * @param department            the department shown in Setup Assistant
 * @param supportPhoneNumber    the support phone number shown in Setup Assistant
 * @param supportEmailAddress   the support email address shown in Setup Assistant
 * @param anchorCerts           base64 DER certificates the Mac trusts for the enrollment URL
 * @param skipSetupItems        the Setup Assistant panes to skip
 * @param language              the language Setup Assistant uses
 * @param region                the region Setup Assistant uses
 * @param devices               serial numbers to assign the profile to at once
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record AbmProfileRequest(@JsonProperty("profile_name") String profileName,
                                @JsonProperty("url") String url,
                                @JsonProperty("is_supervised") Boolean isSupervised,
                                @JsonProperty("is_mandatory") Boolean isMandatory,
                                @JsonProperty("is_mdm_removable") Boolean isMdmRemovable,
                                @JsonProperty("await_device_configured") Boolean awaitDeviceConfigured,
                                @JsonProperty("department") String department,
                                @JsonProperty("support_phone_number") String supportPhoneNumber,
                                @JsonProperty("support_email_address") String supportEmailAddress,
                                @JsonProperty("anchor_certs") List<String> anchorCerts,
                                @JsonProperty("skip_setup_items") List<String> skipSetupItems,
                                @JsonProperty("language") String language,
                                @JsonProperty("region") String region,
                                @JsonProperty("devices") List<String> devices) {
}

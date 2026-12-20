package com.korur.oba.connect.apple.abm.dto.api;

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK
import java.time.Instant;

/**
 * A device of Apple's device list, with the fields Ulak reads; Apple's other fields are ignored.
 *
 * @param serialNumber       the serial number
 * @param model              the model name, such as MacBook Pro
 * @param description        Apple's description of the hardware
 * @param color              the color
 * @param assetTag           the organization's asset tag, when set
 * @param os                 the operating system, such as OSX
 * @param deviceFamily       the family, such as Mac
 * @param profileStatus      empty, assigned, pushed or removed
 * @param profileUuid        the enrollment profile assigned to the device
 * @param profileAssignTime  when the profile was assigned
 * @param profilePushTime    when the device fetched the profile
 * @param deviceAssignedDate when the device was assigned to this MDM server
 * @param deviceAssignedBy   who assigned the device to this MDM server
 * @param opType             in a sync: added, modified or deleted
 * @param opDate             in a sync: when that change happened
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AbmDevice(@JsonProperty("serial_number") String serialNumber,
                        @JsonProperty("model") String model,
                        @JsonProperty("description") String description,
                        @JsonProperty("color") String color,
                        @JsonProperty("asset_tag") String assetTag,
                        @JsonProperty("os") String os,
                        @JsonProperty("device_family") String deviceFamily,
                        @JsonProperty("profile_status") String profileStatus,
                        @JsonProperty("profile_uuid") String profileUuid,
                        @JsonProperty("profile_assign_time") Instant profileAssignTime,
                        @JsonProperty("profile_push_time") Instant profilePushTime,
                        @JsonProperty("device_assigned_date") Instant deviceAssignedDate,
                        @JsonProperty("device_assigned_by") String deviceAssignedBy,
                        @JsonProperty("op_type") String opType,
                        @JsonProperty("op_date") Instant opDate) {
}

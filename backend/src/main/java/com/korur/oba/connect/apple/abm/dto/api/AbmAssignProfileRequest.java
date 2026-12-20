package com.korur.oba.connect.apple.abm.dto.api;

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK
import java.util.List;

/**
 * The body of POST /profile/devices.
 *
 * @param profileUuid the profile to assign
 * @param devices     the serial numbers, at most 1000 per call
 */
public record AbmAssignProfileRequest(@JsonProperty("profile_uuid") String profileUuid,
                                      @JsonProperty("devices") List<String> devices) {
}

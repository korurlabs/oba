package com.korur.oba.connect.apple.abm.dto.api;

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK
import java.util.Map;

/**
 * Apple's answer to POST /profile and POST /profile/devices.
 *
 * @param profileUuid       the profile's identifier
 * @param devices           the outcome per serial number, such as SUCCESS, NOT_ACCESSIBLE or FAILED
 * @param retryAfterSeconds how long to wait before retrying devices Apple throttled, when it did
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AbmProfileResponse(@JsonProperty("profile_uuid") String profileUuid,
                                 @JsonProperty("devices") Map<String, String> devices,
                                 @JsonProperty("retry_after_seconds") Integer retryAfterSeconds) {
}

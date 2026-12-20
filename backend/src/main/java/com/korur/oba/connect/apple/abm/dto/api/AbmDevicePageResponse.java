package com.korur.oba.connect.apple.abm.dto.api;

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK
import java.time.Instant;
import java.util.List;

/**
 * Apple's answer to POST /server/devices and POST /devices/sync: one page of devices, oldest change
 * first, and the cursor to continue from. The same device may appear more than once in a sync; the
 * entry with the latest op_date is its current state.
 *
 * @param cursor       the position to send with the next fetch or sync
 * @param devices      the devices of this page
 * @param fetchedUntil how far the list has been read
 * @param moreToFollow whether another page waits; fetch it at once with the new cursor
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AbmDevicePageResponse(@JsonProperty("cursor") String cursor,
                                    @JsonProperty("devices") List<AbmDevice> devices,
                                    @JsonProperty("fetched_until") Instant fetchedUntil,
                                    @JsonProperty("more_to_follow") boolean moreToFollow) {
}

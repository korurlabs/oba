package com.korur.oba.connect.apple.abm.dto.api;

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * The body of POST /server/devices and POST /devices/sync.
 *
 * @param cursor where the previous answer stopped; left out on the first fetch
 * @param limit  the most devices one answer holds, at most 1000
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record AbmDeviceRequest(@JsonProperty("cursor") String cursor, @JsonProperty("limit") int limit) {
}

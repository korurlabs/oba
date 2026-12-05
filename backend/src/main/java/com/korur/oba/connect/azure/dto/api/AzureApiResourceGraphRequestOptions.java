package com.korur.oba.connect.azure.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK

// 4. Internal

/**
 * The options of a Resource Graph query. The skip token is left out of the first request.
 *
 * @param resultFormat always objectArray, so each row is a JSON object
 * @param top          the rows per page
 * @param skipToken    the token of the page to read, null on the first one
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record AzureApiResourceGraphRequestOptions(
        @JsonProperty("resultFormat") String resultFormat,
        @JsonProperty("$top") int top,
        @JsonProperty("$skipToken") String skipToken
) {
}

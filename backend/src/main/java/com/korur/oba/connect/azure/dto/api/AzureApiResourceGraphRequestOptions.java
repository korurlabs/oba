package com.korur.oba.connect.azure.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK

// 4. Internal

/**
 * Purpose:
 * Holds the options of a Resource Graph query.
 *
 * Bigger picture:
 * The skip token is left out of the first request, so Azure starts at the first page; later requests
 * carry the token of the page before.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 * @param resultFormat always objectArray, so each row is a JSON object
 * @param top          the rows per page
 * @param skipToken    the token of the page to read, null on the first one
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record AzureApiResourceGraphRequestOptions(

        // Always objectArray, so each row is a JSON object.
        @JsonProperty("resultFormat") String resultFormat,

        // The rows per page.
        @JsonProperty("$top") int top,

        // The token of the page to read, null on the first one.
        @JsonProperty("$skipToken") String skipToken
) {
}

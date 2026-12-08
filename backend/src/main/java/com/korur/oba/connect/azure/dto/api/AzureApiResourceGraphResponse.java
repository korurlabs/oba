package com.korur.oba.connect.azure.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK
import java.util.List;

// 4. Internal

/**
 * Purpose:
 * Holds one page of a Resource Graph query.
 *
 * Bigger picture:
 * The Resource Manager client follows the skip token to the next page and refuses a result Azure cut
 * without one, so a caller never takes a cut list for complete.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 * @param resultTruncated "true" when Azure cut the result without a skip token to read the rest
 * @param skipToken       the token of the next page, null on the last one
 * @param data            the rows of this page
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AzureApiResourceGraphResponse(

        // "true" when Azure cut the result without a skip token to read the rest.
        @JsonProperty("resultTruncated") String resultTruncated,

        // The token of the next page, null on the last one.
        @JsonProperty("$skipToken") String skipToken,

        // The rows of this page.
        @JsonProperty("data") List<AzureApiResourceGraphRow> data
) {
}

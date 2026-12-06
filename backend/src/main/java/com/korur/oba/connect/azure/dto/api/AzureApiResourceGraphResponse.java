package com.korur.oba.connect.azure.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK
import java.util.List;

// 4. Internal

/**
 * One page of a Resource Graph query.
 *
 * @param resultTruncated "true" when Azure cut the result without a skip token to read the rest
 * @param skipToken       the token of the next page, null on the last one
 * @param data            the rows of this page
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AzureApiResourceGraphResponse(
        @JsonProperty("resultTruncated") String resultTruncated,
        @JsonProperty("$skipToken") String skipToken,
        @JsonProperty("data") List<AzureApiResourceGraphRow> data
) {
}

package com.korur.oba.connect.azure.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK
import java.util.List;

// 4. Internal

/**
 * The body of POST /providers/Microsoft.ResourceGraph/resources.
 *
 * @param subscriptions the subscription ids the query runs over
 * @param query         the Kusto query
 * @param options       paging and format options
 */
public record AzureApiResourceGraphRequest(
        @JsonProperty("subscriptions") List<String> subscriptions,
        @JsonProperty("query") String query,
        @JsonProperty("options") AzureApiResourceGraphRequestOptions options
) {
}

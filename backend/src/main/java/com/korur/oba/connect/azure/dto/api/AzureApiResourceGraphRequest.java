package com.korur.oba.connect.azure.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK
import java.util.List;

// 4. Internal

/**
 * Purpose:
 * Holds the body of POST /providers/Microsoft.ResourceGraph/resources.
 *
 * Bigger picture:
 * Sent by the Resource Manager client once per page; the query is built from checked literals only, so
 * no caller text reaches Azure as part of the query.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 * @param subscriptions the subscription ids the query runs over
 * @param query         the Kusto query
 * @param options       paging and format options
 */
public record AzureApiResourceGraphRequest(

        // The subscription ids the query runs over.
        @JsonProperty("subscriptions") List<String> subscriptions,

        // The Kusto query.
        @JsonProperty("query") String query,

        // Paging and format options.
        @JsonProperty("options") AzureApiResourceGraphRequestOptions options
) {
}

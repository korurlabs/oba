package com.korur.oba.connect.azure.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK
import java.util.Map;

// 4. Internal

/**
 * One row of a Resource Graph query, with the columns the query projects.
 *
 * @param id             the resource id, as Azure spells it
 * @param name           the resource name
 * @param type           the resource type, lower-cased by Resource Graph
 * @param location       the Azure region
 * @param resourceGroup  the resource group
 * @param subscriptionId the subscription id
 * @param tags           the resource's tags, null when it has none
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AzureApiResourceGraphRow(
        @JsonProperty("id") String id,
        @JsonProperty("name") String name,
        @JsonProperty("type") String type,
        @JsonProperty("location") String location,
        @JsonProperty("resourceGroup") String resourceGroup,
        @JsonProperty("subscriptionId") String subscriptionId,
        @JsonProperty("tags") Map<String, String> tags
) {
}

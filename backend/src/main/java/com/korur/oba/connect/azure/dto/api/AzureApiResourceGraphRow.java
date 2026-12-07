package com.korur.oba.connect.azure.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK
import java.util.Map;

// 4. Internal

/**
 * Purpose:
 * Holds one row of a Resource Graph query, with the columns the query projects.
 *
 * Bigger picture:
 * Read as Azure sends it, so any column may be missing; the Resource Manager client leaves out a row
 * without what an asset needs.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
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

        // The resource id, as Azure spells it.
        @JsonProperty("id") String id,

        // The resource name.
        @JsonProperty("name") String name,

        // The resource type, lower-cased by Resource Graph.
        @JsonProperty("type") String type,

        // The Azure region.
        @JsonProperty("location") String location,

        // The resource group.
        @JsonProperty("resourceGroup") String resourceGroup,

        // The subscription id.
        @JsonProperty("subscriptionId") String subscriptionId,

        // The resource's tags, null when it has none.
        @JsonProperty("tags") Map<String, String> tags
) {
}

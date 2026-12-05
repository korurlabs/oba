package com.korur.oba.connect.azure.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Map;
import java.util.UUID;

// 4. Internal

/**
 * A resource that a Resource Graph query found.
 *
 * @param id             the resource id, as Azure spells it
 * @param name           the resource name
 * @param type           the resource type, lower-cased
 * @param location       the Azure region, null when Azure gives none
 * @param resourceGroup  the resource group, as Azure spells it
 * @param subscriptionId the subscription id
 * @param tags           the resource's tags, empty when it has none
 */
public record AzureGraphResourcePayload(
        String id,
        String name,
        String type,
        String location,
        String resourceGroup,
        UUID subscriptionId,
        Map<String, String> tags
) {
}

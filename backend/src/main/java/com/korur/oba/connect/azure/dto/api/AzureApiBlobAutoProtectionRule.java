package com.korur.oba.connect.azure.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK

// 4. Internal

/**
 * One auto-protection rule, such as leaving out the containers whose name starts with a prefix.
 *
 * @param type    Exclude for a rule that leaves containers out
 * @param pattern the prefix of the containers the rule names
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AzureApiBlobAutoProtectionRule(
        @JsonProperty("type") String type,
        @JsonProperty("pattern") String pattern
) {
}

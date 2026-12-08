package com.korur.oba.connect.azure.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK
import java.util.List;

// 4. Internal

/**
 * Auto-protection of a blob backup: every container is copied, also one created later, unless a
 * rule leaves it out.
 *
 * @param enabled whether auto-protection is on
 * @param rules   the rules that leave containers out
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AzureApiBlobAutoProtectionSettings(
        @JsonProperty("enabled") Boolean enabled,
        @JsonProperty("rules") List<AzureApiBlobAutoProtectionRule> rules
) {
}

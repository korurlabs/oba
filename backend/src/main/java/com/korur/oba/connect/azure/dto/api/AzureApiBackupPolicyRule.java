package com.korur.oba.connect.azure.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK
import java.util.List;

// 4. Internal

/**
 * One rule of a backup policy. A backup rule (AzureBackupRule) carries the data store and the
 * schedule; a retention rule (AzureRetentionRule) carries whether it is the default and its
 * lifecycles.
 *
 * @param objectType AzureBackupRule or AzureRetentionRule
 * @param isDefault  whether a retention rule is the default one
 * @param dataStore  the data store a backup rule copies to
 * @param trigger    when a backup rule runs
 * @param lifecycles how long a retention rule keeps copies, per data store
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AzureApiBackupPolicyRule(
        @JsonProperty("objectType") String objectType,
        @JsonProperty("isDefault") Boolean isDefault,
        @JsonProperty("dataStore") AzureApiBackupDataStore dataStore,
        @JsonProperty("trigger") AzureApiBackupTrigger trigger,
        @JsonProperty("lifecycles") List<AzureApiBackupLifecycle> lifecycles
) {
}

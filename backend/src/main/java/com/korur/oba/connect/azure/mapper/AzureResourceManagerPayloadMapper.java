package com.korur.oba.connect.azure.mapper;

// 1. Framework-level

// 2. Third-party
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.connect.azure.constant.AzureResourceManagerConstant;
import com.korur.oba.connect.azure.dto.AzurePostgresBackupPayload;
import com.korur.oba.connect.azure.dto.AzurePostgresServerPayload;
import com.korur.oba.connect.azure.dto.AzureSubscriptionPayload;
import com.korur.oba.connect.azure.dto.api.AzureApiPostgresBackup;
import com.korur.oba.connect.azure.dto.api.AzureApiPostgresBackupSettings;
import com.korur.oba.connect.azure.dto.api.AzureApiSubscription;

/**
 * Maps Azure Resource Manager's JSON payloads to the payloads the rest of the application reads,
 * so no caller depends on Azure's field names.
 */
@Mapper(componentModel = "spring")
public interface AzureResourceManagerPayloadMapper {

    /**
     * Maps one subscription of the subscription list.
     *
     * @param subscription the subscription as Azure returns it
     * @return the payload
     */
    @Mapping(target = "subscriptionId", source = "subscriptionId")
    @Mapping(target = "displayName", source = "displayName")
    @Mapping(target = "state", source = "state")
    AzureSubscriptionPayload toSubscriptionPayload(AzureApiSubscription subscription);

    /**
     * Maps the subscriptions of one list page.
     *
     * @param subscriptions the subscriptions as Azure returns them
     * @return the payloads, in the same order
     */
    List<AzureSubscriptionPayload> toSubscriptionPayloads(List<AzureApiSubscription> subscriptions);

    /**
     * Maps the backup settings of a PostgreSQL flexible server. The caller checks first that Azure
     * sent the retention days.
     *
     * @param backup the properties.backup object as Azure returns it
     * @return the payload
     */
    @Mapping(target = "backupRetentionDays", source = "backupRetentionDays")
    @Mapping(target = "geoRedundantBackup", source = "geoRedundantBackup", qualifiedByName = "enabledSetting")
    @Mapping(target = "earliestRestoreAt", source = "earliestRestoreDate")
    AzurePostgresServerPayload toPostgresServerPayload(AzureApiPostgresBackupSettings backup);

    /**
     * Maps one backup of a PostgreSQL flexible server. The caller checks first that Azure sent its
     * name, type and completion time.
     *
     * @param backup the backup as Azure returns it
     * @return the payload
     */
    @Mapping(target = "name", source = "name")
    @Mapping(target = "backupType", source = "properties.backupType")
    @Mapping(target = "completedAt", source = "properties.completedTime")
    AzurePostgresBackupPayload toPostgresBackupPayload(AzureApiPostgresBackup backup);

    /**
     * Reads an Enabled/Disabled setting of Azure; anything but Enabled, ignoring case, is off.
     *
     * @param value the setting as Azure spells it, possibly null
     * @return true when the setting is Enabled
     */
    @Named("enabledSetting")
    default boolean isEnabled(String value) {
        return AzureResourceManagerConstant.VALUE_ENABLED.equalsIgnoreCase(value);
    }
}

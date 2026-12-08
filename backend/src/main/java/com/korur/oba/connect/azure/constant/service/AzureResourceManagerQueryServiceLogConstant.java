package com.korur.oba.connect.azure.constant.service;

/**
 * Log messages of the Azure Resource Manager query service.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AzureResourceManagerQueryServiceLogConstant {

    private AzureResourceManagerQueryServiceLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String LISTING_SUBSCRIPTIONS = "Listing the Azure subscriptions of connection {}";
    public static final String CONNECTION_NOT_FOUND = "Azure connection {} not found for a Resource Manager read";
    public static final String LISTING_RESOURCE_INVENTORY =
            "Listing the subscriptions and resources visible through Azure connection {} of organization {}";
    public static final String READING_POSTGRES_SERVER_WITH_BACKUPS =
            "Reading a PostgreSQL flexible server and its backups through Azure connection {} of organization {}";
    public static final String POSTGRES_SERVER_NOT_FOUND =
            "Azure has no such PostgreSQL flexible server, or the identity cannot see it. Connection: {}";
    public static final String BACKUP_INSTANCES_LISTING =
            "Listing the backup instances of an Azure Backup vault through Azure connection {} of organization {}";
    public static final String BACKUP_INSTANCES_LISTED =
            "Listed {} backup instances of an Azure Backup vault through Azure connection {}";
    public static final String BACKUP_VAULT_NOT_FOUND =
            "Azure has no such backup vault, or the identity cannot see it. Connection: {}";
    public static final String STORAGE_BLOB_BACKUP_READING =
            "Reading the blob backup of a storage account through Azure connection {} of organization {}";
    public static final String STORAGE_BLOB_BACKUP_READ =
            "Read the blob backup of a storage account through Azure connection {}: {} containers, {} copy jobs";
    public static final String BACKUP_INSTANCE_NOT_FOUND =
            "Azure no longer has the backup instance, or the identity cannot see it. Connection: {}";
    public static final String PROTECTED_STORAGE_ACCOUNT_NOT_FOUND =
            "Azure has no storage account the backup instance protects, or the identity cannot see it. Connection: {}";
    public static final String BACKUP_POLICY_NOT_FOUND =
            "Azure has no backup policy the backup instance names. Connection: {}";
}

package com.korur.oba.apps.kazan.backup.enums;

/**
 * The kind of system a backup source is, which decides how its backups are read.
 *
 * A value is named after the protected resource as Azure names it, never after the vault or service
 * that backs it up, so a second way of backing up the same resource keeps the same value.
 */
public enum BackupSystem {

    // An Azure Database for PostgreSQL Flexible Server, read through an Azure connection.
    AZURE_POSTGRESQL_FLEXIBLE,

    // The blob service of an Azure storage account, backed up as a blob backup instance of an Azure
    // Backup vault and read through an Azure connection.
    AZURE_STORAGE_BLOB
}

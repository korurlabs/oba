package com.korur.oba.connect.azure.constant.client;

/**
 * Log messages of the Azure Resource Manager client. No message carries a token, the Authorization
 * header or the body of an error answer; a failure names its operation, connection and status.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AzureResourceManagerClientLogConstant {

    private AzureResourceManagerClientLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String OPERATION_LIST_SUBSCRIPTIONS = "list subscriptions";
    public static final String OPERATION_GET_POSTGRES_SERVER = "get PostgreSQL flexible server";
    public static final String OPERATION_LIST_POSTGRES_BACKUPS = "list PostgreSQL flexible server backups";
    public static final String OPERATION_QUERY_RESOURCE_GRAPH = "query Resource Graph";
    public static final String OPERATION_GET_BACKUP_VAULT = "get backup vault";
    public static final String OPERATION_LIST_BACKUP_INSTANCES = "list backup instances";
    public static final String OPERATION_GET_BACKUP_INSTANCE = "get backup instance";
    public static final String OPERATION_GET_BACKUP_POLICY = "get backup policy";
    public static final String OPERATION_LIST_BACKUP_JOBS = "list backup jobs";
    public static final String OPERATION_GET_BLOB_SERVICE = "get blob service properties";
    public static final String OPERATION_LIST_BLOB_CONTAINERS = "list blob containers";

    public static final String RESOURCES_LOADED = "Loaded {} Azure resources through Resource Graph. Connection: {}";
    public static final String RESOURCE_INCOMPLETE =
            "Resource Graph returned a resource without its id, name, type or subscription; left out. Connection: {}";
    public static final String RESOURCE_GRAPH_TRUNCATED =
            "Resource Graph cut the result without a skip token; the list is incomplete. Connection: {}";
    public static final String RESOURCE_GRAPH_ABSENT = "Resource Graph answered 404 to a query. Connection: {}";

    // Refuses a Resource Graph query without a resource type, which would read every resource.
    public static final String RESOURCE_TYPES_REQUIRED = "At least one resource type is required";
    // Refuses a type that is not a lower-case Azure resource type, so no text can change the query.
    public static final String RESOURCE_TYPE_INVALID = "Not a lower-case Azure resource type";

    public static final String SUBSCRIPTIONS_LOADED = "Loaded {} Azure subscriptions of connection {}";
    public static final String SUBSCRIPTION_INCOMPLETE =
            "Azure listed a subscription without its id, name or state; left out. Connection: {}";
    public static final String POSTGRES_SERVER_LOADED =
            "Loaded the backup settings of a PostgreSQL flexible server. Connection: {}";
    public static final String POSTGRES_BACKUP_SETTINGS_ABSENT =
            "Azure returned a PostgreSQL flexible server without its backup retention. Connection: {}";
    public static final String POSTGRES_BACKUPS_LOADED =
            "Loaded {} backups of a PostgreSQL flexible server. Connection: {}";
    public static final String POSTGRES_BACKUP_INCOMPLETE =
            "Azure listed a PostgreSQL backup without its name, type or completion time; left out. Connection: {}";
    public static final String NEXT_PAGE_ABSENT =
            "Azure Resource Manager answered 404 to a next page link. Operation: {}, Connection: {}";
    public static final String CALL_REDIRECT_REFUSED =
            "Azure Resource Manager answered with a redirect; not followed. Operation: {}, Connection: {}, Status: {}";
    public static final String RESOURCE_ABSENT = "Azure Resource Manager has no such resource. Operation: {}, Connection: {}";
    public static final String SUBSCRIPTIONS_ABSENT =
            "Azure Resource Manager answered 404 to the subscription list. Connection: {}";
    public static final String NEXT_LINK_REFUSED =
            "Azure Resource Manager sent a next page link outside its own host; not followed. Operation: {}, Connection: {}";
    public static final String PAGE_LIMIT_REACHED =
            "Azure Resource Manager kept sending next page links; stopped after {} pages. Operation: {}, Connection: {}";
    public static final String CALL_FAILED_STATUS =
            "Azure Resource Manager call failed. Operation: {}, Connection: {}, Status: {}";
    public static final String CALL_RESPONSE_UNREADABLE =
            "Azure Resource Manager answered with a body that could not be read. Operation: {}, Connection: {}, Cause: {}";
    public static final String BODY_ABSENT = "no body";
    public static final String CALL_FAILED_IO =
            "Azure Resource Manager call failed without an answer. Operation: {}, Connection: {}";

    public static final String BACKUP_VAULT_LOADED = "Loaded an Azure Backup vault. Connection: {}";
    public static final String BACKUP_INSTANCES_LOADED = "Loaded {} backup instances of an Azure Backup vault. Connection: {}";
    public static final String BACKUP_INSTANCE_INCOMPLETE =
            "Azure listed a backup instance without its id, name or protected resource; left out. Connection: {}";
    public static final String BACKUP_INSTANCE_LOADED = "Loaded a backup instance of an Azure Backup vault. Connection: {}";
    public static final String BACKUP_INSTANCE_ANSWER_INCOMPLETE =
            "Azure returned a backup instance without its id, name or protected resource. Connection: {}";
    public static final String BACKUP_POLICY_LOADED = "Loaded an Azure Backup policy. Connection: {}";
    public static final String BACKUP_POLICY_VALUE_UNREADABLE =
            "Azure returned a backup policy value Kazan cannot read; left empty. Value: {}, Connection: {}";
    public static final String BACKUP_JOBS_LOADED =
            "Loaded {} backup jobs of one instance out of {} jobs of the vault. Connection: {}";
    public static final String BACKUP_JOB_VALUE_UNREADABLE =
            "Azure listed a backup job value Kazan cannot read; left empty. Value: {}, Job: {}, Connection: {}";
    public static final String BLOB_SERVICE_LOADED = "Loaded the blob service properties of a storage account. Connection: {}";
    public static final String BLOB_SERVICE_PROPERTIES_ABSENT =
            "Azure returned a blob service without its properties. Connection: {}";
    public static final String BLOB_CONTAINERS_LOADED = "Loaded {} containers of a storage account. Connection: {}";
    public static final String BLOB_CONTAINER_INCOMPLETE =
            "Azure listed a container without its name; left out. Connection: {}";
    public static final String VALUE_START_TIME = "startTime";
    public static final String VALUE_END_TIME = "endTime";
    public static final String VALUE_DURATION = "duration";
    public static final String VALUE_SCHEDULE = "schedule";
    public static final String VALUE_RETENTION = "retention";
}

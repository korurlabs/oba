package com.korur.oba.connect.notification.config;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

// 2. Third-party
import com.azure.core.credential.TokenCredential;
import com.azure.identity.ClientSecretCredentialBuilder;
import com.azure.identity.WorkloadIdentityCredentialBuilder;
import com.microsoft.graph.serviceclient.GraphServiceClient;

// 3. Java SDK

// 4. Internal
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.connect.notification.constant.config.MsGraphClientConfigLogConstant.*;

/**
 * Configuration of the Microsoft Graph client that sends and checks mail.
 *
 * On AKS the workload identity webhook mounts a federated service account token and names its
 * file in AZURE_FEDERATED_TOKEN_FILE, with the client and tenant of the app registration in
 * AZURE_CLIENT_ID and AZURE_TENANT_ID. When that file is configured the client signs in with it,
 * so no client secret has to be stored or rotated in production. Without it, as on a developer
 * machine, the client falls back to the client secret of the app registration.
 */
@Configuration("emailMsGraphClientConfig")
public class MsGraphClientConfig {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(MsGraphClientConfig.class);

    private final String clientId;
    private final String clientSecret;
    private final String tenantId;
    private final String scope;
    private final String federatedTokenFile;
    private final String workloadClientId;
    private final String workloadTenantId;
    private final LoggingService loggingService;

    /**
     * Creates the configuration.
     *
     * @param clientId           client id of the app registration, for the client secret
     * @param clientSecret       client secret of the app registration, for local development
     * @param tenantId           tenant of the app registration, for the client secret
     * @param scope              the Graph scope requested for every token
     * @param federatedTokenFile path of the federated token the webhook mounts, blank off AKS
     * @param workloadClientId   client id the webhook takes from the service account annotation
     * @param workloadTenantId   tenant the webhook injects
     * @param loggingService     the application logger
     */
    public MsGraphClientConfig(@Value("${microsoft.client.id}") String clientId,
                               @Value("${microsoft.client.secret}") String clientSecret,
                               @Value("${microsoft.tenant.id}") String tenantId,
                               @Value("${microsoft.scope}") String scope,
                               @Value("${microsoft.federated-token-file}") String federatedTokenFile,
                               @Value("${microsoft.workload-identity.client-id}") String workloadClientId,
                               @Value("${microsoft.workload-identity.tenant-id}") String workloadTenantId,
                               LoggingService loggingService) {
        this.clientId = clientId;
        this.clientSecret = clientSecret;
        this.tenantId = tenantId;
        this.scope = scope;
        this.federatedTokenFile = federatedTokenFile;
        this.workloadClientId = workloadClientId;
        this.workloadTenantId = workloadTenantId;
        this.loggingService = loggingService;
    }

    /**
     * Creates the Graph client of the mail notifications.
     *
     * @return the client, signed in with {@link #graphCredential()}
     */
    @Bean(name = "emailGraphServiceClient")
    public GraphServiceClient graphServiceClient() {
        return new GraphServiceClient(graphCredential(), scope);
    }

    /**
     * Chooses the credential: workload identity when a federated token file is configured,
     * otherwise the client secret. A workload identity without its client or tenant id fails
     * here, at startup, rather than on the first mail.
     *
     * @return the credential the Graph client requests its tokens with
     */
    TokenCredential graphCredential() {
        if (federatedTokenFile != null && !federatedTokenFile.isBlank()) {
            loggingService.info(LOG_PREFIX, LogLayer.CONFIG, USING_WORKLOAD_IDENTITY);
            return new WorkloadIdentityCredentialBuilder()
                    .tokenFilePath(federatedTokenFile)
                    .clientId(workloadClientId)
                    .tenantId(workloadTenantId)
                    .build();
        }
        loggingService.info(LOG_PREFIX, LogLayer.CONFIG, USING_CLIENT_SECRET);
        return new ClientSecretCredentialBuilder()
                .tenantId(tenantId)
                .clientId(clientId)
                .clientSecret(clientSecret)
                .build();
    }
}

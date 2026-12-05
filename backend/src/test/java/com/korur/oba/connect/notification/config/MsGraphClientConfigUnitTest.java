package com.korur.oba.connect.notification.config;

// 1. Framework-level
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;

// 2. Third-party
import com.azure.core.credential.TokenCredential;
import com.azure.identity.ClientSecretCredential;
import com.azure.identity.WorkloadIdentityCredential;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.connect.notification.constant.config.MsGraphClientConfigLogConstant.USING_CLIENT_SECRET;
import static com.korur.oba.connect.notification.constant.config.MsGraphClientConfigLogConstant.USING_WORKLOAD_IDENTITY;

/**
 * The Graph mail client signs in with the federated token on AKS and with the client secret
 * everywhere else. Building a credential reads no file and calls no endpoint, so both branches
 * run without Azure.
 */
@ExtendWith(MockitoExtension.class)
class MsGraphClientConfigUnitTest {

    private static final String SCOPE = "https://graph.microsoft.com/.default";
    private static final String CLIENT_SECRET = "local-secret";
    private static final String TOKEN_FILE = "/var/run/secrets/azure/tokens/azure-identity-token";
    private static final String BLANK = "";

    @Mock
    private LoggingService loggingService;

    private MsGraphClientConfig config(String federatedTokenFile) {
        return new MsGraphClientConfig(UUID.randomUUID().toString(), CLIENT_SECRET, UUID.randomUUID().toString(),
                SCOPE, federatedTokenFile, UUID.randomUUID().toString(), UUID.randomUUID().toString(),
                loggingService);
    }

    @Test
    void graphCredential_federatedTokenFileSet_returnsWorkloadIdentityCredential() {
        // Arrange
        MsGraphClientConfig config = config(TOKEN_FILE);

        // Act
        TokenCredential credential = config.graphCredential();

        // Assert
        assertThat(credential).isInstanceOf(WorkloadIdentityCredential.class);
        verify(loggingService).info(any(), eq(LogLayer.CONFIG), eq(USING_WORKLOAD_IDENTITY));
    }

    @Test
    void graphCredential_federatedTokenFileBlank_returnsClientSecretCredential() {
        // Arrange
        MsGraphClientConfig config = config(BLANK);

        // Act
        TokenCredential credential = config.graphCredential();

        // Assert
        assertThat(credential).isInstanceOf(ClientSecretCredential.class);
        verify(loggingService).info(any(), eq(LogLayer.CONFIG), eq(USING_CLIENT_SECRET));
    }
}

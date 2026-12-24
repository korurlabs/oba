package com.korur.oba.connect.cloudflare.fixture;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.cloudflare.entity.CloudflareConnection;

/**
 * Purpose:
 * Values and connections the Cloudflare connection tests share.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public final class CloudflareConnectionTestData {

    public static final String TEAM_DOMAIN = "korur.cloudflareaccess.com";
    public static final String OTHER_TEAM_DOMAIN = "korurays.cloudflareaccess.com";
    public static final String AUD_TAG = "4714c1358e65fe4b408ad6d432a5f878f08194bdb4752441fd56faefa9b2b6f2";
    public static final String OTHER_AUD_TAG = "a1b2c3d4e5f60718293a4b5c6d7e8f90a1b2c3d4e5f60718293a4b5c6d7e8f90";

    private CloudflareConnectionTestData() {
        throw new UnsupportedOperationException("Test data class should not be instantiated");
    }

    /**
     * Purpose:
     * A stored connection of the organization, as create left it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param connectionId   the connection ID
     * @param organizationId the owning organization
     * @return the connection
     */
    public static CloudflareConnection aStoredConnection(UUID connectionId, UUID organizationId) {
        return CloudflareConnection.builder()
                .id(connectionId)
                .teamDomain(TEAM_DOMAIN)
                .audTag(AUD_TAG)
                .version(3L)
                .organizationId(organizationId)
                .build();
    }
}

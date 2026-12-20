package com.korur.oba.connect.apple.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.constant.AppleAcmeConstant;
import com.korur.oba.connect.apple.dto.response.AppleAcmeDirectoryResponse;
import com.korur.oba.connect.apple.properties.ApplePlatformSettings;

/**
 * Purpose:
 * Builds the public URLs of an Apple connection's ACME server.
 *
 * Bigger picture:
 * Behind the proxy the api sees an internal address, so every URL a Mac is given, and every url a signed
 * request must name, starts with the configured public device origin, never the request's host. The
 * device chains refuse every request while that origin is missing, so these methods are only reached
 * when it is set.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Component
@RequiredArgsConstructor
public class AppleAcmeUrlHelper {

    private final ApplePlatformSettings applePlatformSettings;

    /**
     * Purpose:
     * Builds the URL of a top-level resource of a connection, such as the directory or new-order.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param connectionId the connection
     * @param resource     the resource name
     * @return the public URL
     */
    public String buildUrl(UUID connectionId, String resource) {
        return applePlatformSettings.getAcmeBaseUrl() + AppleAcmeConstant.PATH_PREFIX + connectionId + "/" + resource;
    }

    /**
     * Purpose:
     * Builds the URL of one account, order, authorization, challenge, finalize or certificate resource.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param connectionId the connection
     * @param resource     the resource name
     * @param id           the id of the account or order
     * @return the public URL
     */
    public String buildUrl(UUID connectionId, String resource, UUID id) {
        return buildUrl(connectionId, resource) + "/" + id;
    }

    /**
     * Purpose:
     * Builds the Link header value every ACME response carries, pointing at the directory.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param connectionId the connection
     * @return the header value
     */
    public String buildIndexLink(UUID connectionId) {
        return String.format(AppleAcmeConstant.LINK_INDEX_FORMAT,
                buildUrl(connectionId, AppleAcmeConstant.RESOURCE_DIRECTORY));
    }

    /**
     * Purpose:
     * Builds the directory of a connection, the URLs a Mac starts from.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param connectionId the connection
     * @return the directory
     */
    public AppleAcmeDirectoryResponse buildDirectory(UUID connectionId) {
        return new AppleAcmeDirectoryResponse(
                buildUrl(connectionId, AppleAcmeConstant.RESOURCE_NEW_NONCE),
                buildUrl(connectionId, AppleAcmeConstant.RESOURCE_NEW_ACCOUNT),
                buildUrl(connectionId, AppleAcmeConstant.RESOURCE_NEW_ORDER));
    }
}

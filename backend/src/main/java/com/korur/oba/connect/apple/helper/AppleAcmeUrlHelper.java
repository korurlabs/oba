package com.korur.oba.connect.apple.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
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
     * Builds the public URL a signed request must name: the device origin and the request path.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param requestPath the request URI, without query
     * @return the public URL
     */
    public String buildRequestUrl(String requestPath) {
        return applePlatformSettings.getAcmeBaseUrl() + requestPath;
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

    /**
     * Purpose:
     * Tells whether a URL a Mac signed names the expected URL. Scheme and host compare without case, as
     * RFC 3986 allows; port and path compare exactly, and a query or fragment never matches. The expected URL
     * is built from the decoded request path the routing serves, so the signed URL must name that same
     * canonical path: a percent-encoded variant of it never matches, and an expected URL that does not
     * parse matches nothing.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param signedUrl   the url or kid from the protected header
     * @param expectedUrl the URL built from the public origin
     * @return true when both name the same resource
     */
    public boolean isSameUrl(String signedUrl, String expectedUrl) {
        // Read the signed URL; one that does not parse names nothing.
        Optional<URI> signed = parseUrl(signedUrl);
        // Read the expected URL the same way; a decoded path that is no valid URL names nothing.
        Optional<URI> expected = parseUrl(expectedUrl);
        // Compare them part by part.
        return isSameResource(signed, expected);
    }

    private static Optional<URI> parseUrl(String url) {
        if (url == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(new URI(url));
        } catch (URISyntaxException e) {
            // rule-10-no-op -- reason: an unparsable URL names no resource, so the request is refused with 401
            return Optional.empty();
        }
    }

    private static boolean isSameResource(Optional<URI> signed, Optional<URI> expectedUrl) {
        if (signed.isEmpty() || expectedUrl.isEmpty() || signed.get().getScheme() == null
                || signed.get().getHost() == null) {
            return false;
        }
        URI actual = signed.get();
        URI expected = expectedUrl.get();
        return actual.getScheme().toLowerCase(Locale.ROOT).equals(expected.getScheme().toLowerCase(Locale.ROOT))
                && actual.getHost().toLowerCase(Locale.ROOT).equals(expected.getHost().toLowerCase(Locale.ROOT))
                && actual.getPort() == expected.getPort()
                && Objects.equals(actual.getRawPath(), expected.getRawPath())
                && actual.getRawQuery() == null
                && actual.getRawFragment() == null;
    }
}

package com.korur.oba.dojo.security.filter;

// 1. Framework-level
import org.springframework.http.HttpMethod;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

// 2. Third-party

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;

// 4. Internal
import com.korur.oba.dojo.security.constant.SecurityConstant;

/**
 * Purpose:
 * The request matchers of the two ACME security chains.
 *
 * Bigger picture:
 * Each matcher lists exact methods and paths with one wildcard for the connection segment and no
 * trailing wildcard, so no request matches both chains and their order never decides which one runs.
 * A request on an ACME path with another method matches neither and falls to the default chain, which
 * answers 401.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
public final class UlakAcmeRequestMatchers {

    private UlakAcmeRequestMatchers() {
        throw new UnsupportedOperationException("Utility class should not be instantiated");
    }

    /**
     * Purpose:
     * Matches the unsigned reads: GET of the directory, HEAD and GET of a new nonce.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @return the matcher of the directory chain
     */
    public static RequestMatcher directory() {
        PathPatternRequestMatcher.Builder paths = PathPatternRequestMatcher.withDefaults();
        return new OrRequestMatcher(
                paths.matcher(HttpMethod.GET, SecurityConstant.ULAK_ACME_DIRECTORY_PATH),
                paths.matcher(HttpMethod.HEAD, SecurityConstant.ULAK_ACME_NEW_NONCE_PATH),
                paths.matcher(HttpMethod.GET, SecurityConstant.ULAK_ACME_NEW_NONCE_PATH));
    }

    /**
     * Purpose:
     * Matches the signed requests: a POST on each JWS path.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @return the matcher of the signed chain
     */
    public static RequestMatcher signed() {
        PathPatternRequestMatcher.Builder paths = PathPatternRequestMatcher.withDefaults();
        List<RequestMatcher> matchers = new ArrayList<>();
        for (String path : SecurityConstant.ULAK_ACME_SIGNED_PATHS) {
            matchers.add(paths.matcher(HttpMethod.POST, path));
        }
        return new OrRequestMatcher(matchers);
    }
}

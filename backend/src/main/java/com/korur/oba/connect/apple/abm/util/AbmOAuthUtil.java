package com.korur.oba.connect.apple.abm.util;

// 3. Java SDK
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Base64;
import java.util.Map;
import java.util.TreeMap;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

// 4. Internal
import com.korur.oba.connect.apple.abm.constant.AbmConstant;
import com.korur.oba.connect.apple.abm.dto.AbmServerToken;

/**
 * Builds the OAuth 1.0a Authorization header of Apple's GET /session: the server token's consumer key
 * and access token, signed with HMAC-SHA1 under its consumer secret and access secret (RFC 5849). The
 * session call carries no query or body, so the signature covers only the OAuth parameters.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AbmOAuthUtil {

    private AbmOAuthUtil() {
        throw new UnsupportedOperationException("Utility class should not be instantiated");
    }

    /**
     * Builds the signed Authorization header of a GET request.
     *
     * @param serverToken the decrypted server token
     * @param url         the full URL of the request, without a query
     * @param timestamp   seconds since the epoch
     * @param nonce       a random value never used before with this timestamp
     * @return the header value, on one line
     * @throws GeneralSecurityException when the JDK offers no HMAC-SHA1, which every JDK must
     */
    public static String buildAuthorizationHeader(AbmServerToken serverToken, String url, long timestamp,
                                                  String nonce) throws GeneralSecurityException {
        // The OAuth parameters in name order, as the signature base string needs them.
        Map<String, String> parameters = buildOAuthParameters(serverToken, timestamp, nonce);
        // Sign the request with both secrets, so only the holder of the token can open a session.
        String signature = signRequest(serverToken, url, parameters);
        parameters.put("oauth_signature", signature);
        // Apple wants the header on one line, realm first.
        return buildHeader(parameters);
    }

    private static Map<String, String> buildOAuthParameters(AbmServerToken serverToken, long timestamp,
                                                            String nonce) {
        Map<String, String> parameters = new TreeMap<>();
        parameters.put("oauth_consumer_key", serverToken.consumerKey());
        parameters.put("oauth_nonce", nonce);
        parameters.put("oauth_signature_method", AbmConstant.OAUTH_SIGNATURE_METHOD);
        parameters.put("oauth_timestamp", Long.toString(timestamp));
        parameters.put("oauth_token", serverToken.accessToken());
        parameters.put("oauth_version", AbmConstant.OAUTH_VERSION);
        return parameters;
    }

    private static String signRequest(AbmServerToken serverToken, String url, Map<String, String> parameters)
            throws GeneralSecurityException {
        // Join the encoded parameters in name order.
        StringBuilder normalized = new StringBuilder();
        for (Map.Entry<String, String> parameter : parameters.entrySet()) {
            if (!normalized.isEmpty()) {
                normalized.append('&');
            }
            normalized.append(encode(parameter.getKey())).append('=').append(encode(parameter.getValue()));
        }
        String baseString = "GET&" + encode(url) + "&" + encode(normalized.toString());
        String signingKey = encode(serverToken.consumerSecret()) + "&" + encode(serverToken.accessSecret());
        Mac mac = Mac.getInstance(AbmConstant.HMAC_ALGORITHM);
        mac.init(new SecretKeySpec(signingKey.getBytes(StandardCharsets.UTF_8), AbmConstant.HMAC_ALGORITHM));
        return Base64.getEncoder().encodeToString(mac.doFinal(baseString.getBytes(StandardCharsets.UTF_8)));
    }

    private static String buildHeader(Map<String, String> parameters) {
        StringBuilder header = new StringBuilder("OAuth realm=\"").append(AbmConstant.OAUTH_REALM).append('"');
        // Each parameter, the signature included, percent-encoded inside quotes.
        for (Map.Entry<String, String> parameter : parameters.entrySet()) {
            header.append(", ").append(parameter.getKey()).append("=\"").append(encode(parameter.getValue()))
                    .append('"');
        }
        return header.toString();
    }

    /**
     * Percent-encodes a value as OAuth 1.0a requires: only RFC 3986 unreserved characters stay.
     */
    public static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20").replace("*", "%2A")
                .replace("%7E", "~");
    }
}

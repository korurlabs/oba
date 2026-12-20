package com.korur.oba.connect.apple.abm.constant;

// 3. Java SDK
import java.util.regex.Pattern;

/**
 * Addresses, headers and limits of Apple's device enrollment service (Apple Business Manager's
 * device assignment API), and the shape of the server token Apple Business gives.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AbmConstant {

    private AbmConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    // ── Server token ────────────────────────────────────────────────────────
    public static final String SERVER_TOKEN_LABEL = "ABM server token";
    // The file holds MIME headers, a blank line and the base64 of the CMS envelope; the decrypted
    // envelope holds the same, around the token's JSON.
    public static final Pattern MIME_HEADER_END = Pattern.compile("\\r?\\n\\r?\\n");
    public static final String MIME_HEADER_MARKER = "Content-Type:";
    public static final Pattern WHITESPACE = Pattern.compile("\\s");
    // Apple's decrypted token part holds the JSON between these marker lines, wrapped at 76 characters.
    public static final String MESSAGE_BEGIN_MARKER = "-----BEGIN MESSAGE-----";
    public static final String MESSAGE_END_MARKER = "-----END MESSAGE-----";
    public static final Pattern LINE_BREAK = Pattern.compile("\\r?\\n|\\r");
}

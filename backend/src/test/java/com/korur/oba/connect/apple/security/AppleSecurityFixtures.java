package com.korur.oba.connect.apple.security;

// 3. Java SDK
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

/**
 * Responses of Apple recorded on 2026-12-20 and trimmed to a few entries, so the tests read Apple's
 * real shape without a network.
 */
public final class AppleSecurityFixtures {

    public static final String RELEASES_PAGE = "releases-page.html";
    public static final String RELEASES_PAGE_HOSTILE = "releases-page-hostile.html";
    public static final String RELEASE_NOTES_PAGE = "release-notes-page.html";
    public static final String UPDATE_FEED = "update-feed.json";

    private static final String FOLDER = "/ulak/apple-security/";

    private AppleSecurityFixtures() {
        throw new UnsupportedOperationException("Utility class should not be instantiated");
    }

    /**
     * Reads a recorded response.
     *
     * @param name the file name
     * @return its text
     */
    public static String read(String name) {
        try (InputStream input = AppleSecurityFixtures.class.getResourceAsStream(FOLDER + name)) {
            if (input == null) {
                throw new IllegalStateException("Missing fixture " + name);
            }
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }
}

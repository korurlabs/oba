package com.korur.oba.connect.nvd;

// 2. Third-party
import tools.jackson.databind.json.JsonMapper;

// 3. Java SDK
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

// 4. Internal
import com.korur.oba.connect.nvd.dto.api.NvdCveApiResponse;

/**
 * An NVD CVE API 2.0 answer recorded on 2026-12-20 for google:chrome, trimmed to a few entries and
 * completed by hand with the shapes the parser must handle (a CVSS 4.0 score, a rejected CVE, malformed
 * entries), so the tests read NVD's real shape without a network.
 */
public final class NvdFixtures {

    public static final String CVES_PAGE = "cves-page.json";

    private static final String FOLDER = "/ulak/nvd/";

    private NvdFixtures() {
        throw new UnsupportedOperationException("Utility class should not be instantiated");
    }

    /**
     * Reads a recorded answer as text.
     *
     * @param name the file name
     * @return its text
     */
    public static String read(String name) {
        try (InputStream input = NvdFixtures.class.getResourceAsStream(FOLDER + name)) {
            if (input == null) {
                throw new IllegalStateException("Missing fixture " + name);
            }
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    /**
     * Reads a recorded answer the way the client does.
     *
     * @param name the file name
     * @return the answer
     */
    public static NvdCveApiResponse readResponse(String name) {
        return JsonMapper.builder().build().readValue(read(name), NvdCveApiResponse.class);
    }
}

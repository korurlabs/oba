package com.korur.oba.connect.nvd.properties;

// 2. Third-party
import lombok.Getter;
import lombok.Setter;

/**
 * Configuration of the NVD CVE import, bound from the prefix "oba.integrations.nvd".
 *
 * The API key is optional: without it NVD allows 5 requests in 30 seconds, with it 50, so the import
 * only runs faster. It is sent as NVD's apiKey header and never logged; the class has no toString
 * for that reason.
 */
@Getter
@Setter
public class NvdProperties {

    // NVD's API key; blank imports at the rate allowed without one. Never logged.
    private String apiKey;

    /**
     * Tells whether an API key is configured.
     *
     * @return true when the key is set and not blank
     */
    public boolean hasApiKey() {
        return apiKey != null && !apiKey.isBlank();
    }
}

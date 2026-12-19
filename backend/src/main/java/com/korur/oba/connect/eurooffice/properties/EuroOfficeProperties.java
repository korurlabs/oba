package com.korur.oba.connect.eurooffice.properties;

// 1. Framework-level
import org.springframework.util.StringUtils;

// 2. Third-party
import lombok.Getter;
import lombok.Setter;

// 3. Java SDK
import java.nio.charset.StandardCharsets;

// 4. Internal
import com.korur.oba.connect.eurooffice.constant.EuroOfficeConstant;

/**
 * Configuration of the Euro Office editor server, bound from the prefix "oba.integrations.euro-office".
 *
 * Every string defaults to empty so the application starts without the editor: while any is blank, or the
 * secret is too short for HS256, the feature is off and no token is signed or trusted.
 */
@Getter
@Setter
public class EuroOfficeProperties {

    // The address browsers load the editor from.
    private String publicUrl;

    // The address Oba fetches edited files from, inside the cluster.
    private String internalUrl;

    // The address the editor server reaches Oba at for downloads and callbacks.
    private String backendUrl;

    // The secret both sides sign every token with, used byte for byte as the editor server uses its JWT_SECRET,
    // so surrounding whitespace is part of it. Never logged; class has no toString on purpose.
    private String jwtSecret;

    // The largest file that opens in the editor or is taken back from it.
    private long maxFileBytes = EuroOfficeConstant.DEFAULT_MAX_FILE_BYTES;

    /**
     * Tells whether the editor can be used: every address is set and the secret is long enough for HS256.
     *
     * @return true when the integration is on
     */
    public boolean isConfigured() {
        return StringUtils.hasText(publicUrl)
                && StringUtils.hasText(internalUrl)
                && StringUtils.hasText(backendUrl)
                && StringUtils.hasText(jwtSecret)
                && jwtSecret.getBytes(StandardCharsets.UTF_8).length >= EuroOfficeConstant.MIN_SECRET_BYTES;
    }
}
